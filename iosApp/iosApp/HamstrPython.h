#pragma once
#import <Foundation/Foundation.h>

#ifdef __cplusplus
extern "C" {
#endif

/** Starts the embedded Python runtime once. */
void HamstrPythonStart(void);

/**
 * Runs yt-dlp with [args] (without the program name). Returns what it printed, also when it failed:
 * a playlist may have left some of its files. On failure, *errorOut says why; otherwise it is left alone.
 */
NSString *HamstrYtDlp(NSArray<NSString *> *args, NSString **errorOut);

/** Stops the yt-dlp run under way, as Ctrl+C would. Nothing happens when none runs. */
void HamstrYtDlpStop(void);

#ifdef __cplusplus
}
#endif
