#import "HamstrPython.h"
#import <Python/Python.h>
#import <UIKit/UIKit.h>

static BOOL started = NO;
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

NSString *HamstrYtDlp(NSArray<NSString *> *args, NSString **errorOut) {
    __block NSString *out = nil;
    __block NSString *err = nil;
    // yt-dlp's sockets hang when the interpreter is entered from a changing thread.
    hamstrPythonPerform(^{
        HamstrPythonStartLocked();
        NSMutableArray *argv = [NSMutableArray arrayWithObject:@"yt-dlp"];
        [argv addObjectsFromArray:args];
        NSMutableString *script = [NSMutableString stringWithString:@"import sys, io, yt_dlp\n"];
        [script appendString:@"_out = io.StringIO()\n_err = io.StringIO()\n"];
        [script appendString:@"sys.stdout = _out\nsys.stderr = _err\nsys.stdin = io.StringIO()\n"];
        [script appendString:@"sys.argv = ["];
        for (NSUInteger i = 0; i < argv.count; i++) {
            NSString *escaped = [[argv[i] stringByReplacingOccurrencesOfString:@"\\" withString:@"\\\\"]
                stringByReplacingOccurrencesOfString:@"\"" withString:@"\\\""];
            [script appendFormat:@"\"%@\"%@", escaped, i + 1 == argv.count ? @"" : @", "];
        }
        [script appendString:@"]\n"];
        [script appendString:@"_code = 0\n"];
        [script appendString:@"try:\n    yt_dlp.main()\nexcept SystemExit as e:\n    _code = int(e.code or 0)\nexcept Exception as e:\n    _code = 1\n    _err.write(str(e))\n"];
        PyGILState_STATE gil = PyGILState_Ensure();
        PyObject *main = PyImport_AddModule("__main__");
        PyObject *dict = PyModule_GetDict(main);
        PyObject *result = PyRun_String(script.UTF8String, Py_file_input, dict, dict);
        if (result == NULL) {
            PyErr_Print();
            err = @"yt-dlp failed to start";
        } else {
            Py_DECREF(result);
            PyObject *codeObj = PyDict_GetItemString(dict, "_code");
            long code = codeObj ? PyLong_AsLong(codeObj) : 1;
            PyObject *outObj = PyDict_GetItemString(dict, "_out");
            PyObject *errObj = PyDict_GetItemString(dict, "_err");
            if (outObj) {
                PyObject *s = PyObject_CallMethod(outObj, "getvalue", NULL);
                if (s) { out = [NSString stringWithUTF8String:PyUnicode_AsUTF8(s)]; Py_DECREF(s); }
            }
            if (errObj) {
                PyObject *s = PyObject_CallMethod(errObj, "getvalue", NULL);
                if (s) { err = [NSString stringWithUTF8String:PyUnicode_AsUTF8(s)]; Py_DECREF(s); }
            }
            if (code != 0) {
                err = err.length ? err : (out.length ? out : @"yt-dlp failed");
                out = nil;
            }
        }
        PyGILState_Release(gil);
    });
    if (out == nil && errorOut) *errorOut = err ?: @"yt-dlp failed";
    return out;
}
