#pragma once
#import <Foundation/Foundation.h>

#ifdef __cplusplus
extern "C" {
#endif

/** Starts the embedded Python runtime once. */
void HamstrPythonStart(void);

/**
 * Runs yt-dlp with [args] (without the program name). Returns stdout.
 * On failure, sets *errorOut to the message and returns NULL.
 */
NSString *HamstrYtDlp(NSArray<NSString *> *args, NSString **errorOut);

#ifdef __cplusplus
}
#endif
