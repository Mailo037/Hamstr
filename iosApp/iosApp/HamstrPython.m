#import "HamstrPython.h"
#import <Python/Python.h>
#import <UIKit/UIKit.h>

static volatile BOOL started = NO;
static dispatch_queue_t pythonQueue;

static dispatch_queue_t hamstrPythonQueue(void) {
    static dispatch_once_t once;
    dispatch_once(&once, ^{
        pythonQueue = dispatch_queue_create("app.hamstr.python", DISPATCH_QUEUE_SERIAL);
    });
    return pythonQueue;
}

/** Starts the interpreter on the serial Python queue. Call only from that queue. */
static void HamstrPythonStartLocked(void) {
    if (started) return;
    NSString *home = [[[NSBundle mainBundle] bundlePath] stringByAppendingPathComponent:@"python"];
    NSString *lib = [home stringByAppendingPathComponent:@"lib"];
    NSString *libArm = [home stringByAppendingPathComponent:@"lib-arm64"];
    if (![[NSFileManager defaultManager] fileExistsAtPath:lib] && [[NSFileManager defaultManager] fileExistsAtPath:libArm]) {
        [[NSFileManager defaultManager] createSymbolicLinkAtPath:lib withDestinationPath:@"lib-arm64" error:nil];
    }
    setenv("PYTHONHOME", home.UTF8String, 1);
    NSString *yt = [[[NSBundle mainBundle] bundlePath] stringByAppendingPathComponent:@"yt_dlp_root"];
    setenv("PYTHONPATH", yt.UTF8String, 1);
    setenv("PYTHONOPTIMIZE", "1", 1);
    // iOS keeps its root certificates to itself; Python checks HTTPS against the ones from certifi.
    setenv("SSL_CERT_FILE", [yt stringByAppendingPathComponent:@"certifi/cacert.pem"].UTF8String, 1);
    NSString *tmp = NSTemporaryDirectory();
    setenv("TMPDIR", tmp.UTF8String, 1);
    Py_Initialize();
    // Py_Initialize leaves this thread holding the GIL. Drop it so the next
    // call can take it even when the serial queue lands on another thread.
    PyEval_SaveThread();
    started = YES;
}

/** Runs work on the one thread that owns the interpreter. dispatch_sync would stay on the caller. */
static void hamstrPythonPerform(dispatch_block_t block) {
    dispatch_semaphore_t done = dispatch_semaphore_create(0);
    dispatch_async(hamstrPythonQueue(), ^{
        block();
        dispatch_semaphore_signal(done);
    });
    dispatch_semaphore_wait(done, DISPATCH_TIME_FOREVER);
}

void HamstrPythonStart(void) {
    hamstrPythonPerform(^{
        HamstrPythonStartLocked();
    });
}

/** The thread yt-dlp runs on, for HamstrYtDlpStop; 0 while none runs. Only touched with the GIL held. */
static unsigned long runningThread = 0;

void HamstrYtDlpStop(void) {
    if (!started) return;
    PyGILState_STATE gil = PyGILState_Ensure();
    if (runningThread != 0) PyThreadState_SetAsyncExc(runningThread, PyExc_KeyboardInterrupt);
    PyGILState_Release(gil);
}

/** The text in the io.StringIO called [name]; empty when it can't be read. */
static NSString *hamstrText(PyObject *dict, const char *name) {
    NSString *text = nil;
    PyObject *stream = PyDict_GetItemString(dict, name);
    PyObject *value = stream ? PyObject_CallMethod(stream, "getvalue", NULL) : NULL;
    // A lone surrogate (a broken title) has no UTF-8 form.
    PyObject *bytes = value ? PyUnicode_AsEncodedString(value, "utf-8", "replace") : NULL;
    if (bytes) {
        text = [[NSString alloc] initWithBytes:PyBytes_AsString(bytes) length:(NSUInteger)PyBytes_Size(bytes) encoding:NSUTF8StringEncoding];
    }
    Py_XDECREF(bytes);
    Py_XDECREF(value);
    PyErr_Clear();
    return text ?: @"";
}

static const char *const hamstrScript =
    "import sys, io\n"
    "_out = io.StringIO()\n"
    "_err = io.StringIO()\n"
    "_code = 1\n"
    "sys.stdout, sys.stderr, sys.stdin = _out, _err, io.StringIO()\n"
    "sys.argv = _argv\n"
    "try:\n"
    "    import yt_dlp\n"
    "    yt_dlp.main()\n"
    "    _code = 0\n"
    "except SystemExit as e:\n"
    // The code may be a message too; that is a failure, as for Python itself.
    "    _code = 0 if e.code is None else e.code if isinstance(e.code, int) else 1\n"
    "    if isinstance(e.code, str): _err.write(e.code)\n"
    "except BaseException as e:\n"
    "    _err.write(f'ERROR: {type(e).__name__}: {e}')\n";

NSString *HamstrYtDlp(NSArray<NSString *> *args, NSString **errorOut) {
    __block NSString *out = @"";
    __block NSString *err = nil;
    // yt-dlp's sockets hang when the interpreter is entered from a changing thread.
    hamstrPythonPerform(^{
        HamstrPythonStartLocked();
        PyGILState_STATE gil = PyGILState_Ensure();
        PyObject *dict = PyModule_GetDict(PyImport_AddModule("__main__"));
        // Handed over as Python strings, so nothing in a link or a format can be read as code.
        PyObject *argv = PyList_New(0);
        for (NSString *arg in [@[@"yt-dlp"] arrayByAddingObjectsFromArray:args]) {
            PyObject *s = PyUnicode_FromString(arg.UTF8String ?: "");
            if (s) { PyList_Append(argv, s); Py_DECREF(s); }
        }
        PyDict_SetItemString(dict, "_argv", argv);
        Py_DECREF(argv);

        runningThread = PyThread_get_thread_ident();
        PyObject *result = PyRun_String(hamstrScript, Py_file_input, dict, dict);
        // A stop that came too late for this run must not hit the next one.
        PyThreadState_SetAsyncExc(runningThread, NULL);
        runningThread = 0;
        if (result == NULL) {
            PyErr_Clear();
            err = @"yt-dlp was interrupted";
        } else {
            Py_DECREF(result);
            PyObject *codeObj = PyDict_GetItemString(dict, "_code");
            long code = codeObj ? PyLong_AsLong(codeObj) : 1;
            PyErr_Clear();
            out = hamstrText(dict, "_out");
            if (code != 0) {
                err = hamstrText(dict, "_err");
                if (err.length == 0) err = @"yt-dlp failed";
            }
        }
        PyGILState_Release(gil);
    });
    if (err && errorOut) *errorOut = err;
    return out;
}
