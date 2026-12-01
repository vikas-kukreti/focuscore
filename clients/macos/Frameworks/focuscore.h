#ifndef FOCUSCORE_H
#define FOCUSCORE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// Returns a version string for the FocusCore library. Static storage; do not free.
const char* focuscore_version(void);

// Opens the FocusCore database at the given path.
// Returns 0 on success, non-zero error code on failure.
int32_t focuscore_open(const char* db_path);

// Closes the FocusCore database.
void focuscore_close(void);

// Quick-adds a task with the given title.
// `scheduled_date` may be NULL. Returns a newly allocated task id, or NULL on
// failure. The caller owns the returned string and must release it with
// focuscore_string_free().
char* focuscore_quick_add(const char* title, const char* scheduled_date);

// Releases a string returned by a focuscore_* function. NULL is ignored.
void focuscore_string_free(void* ptr);

#ifdef __cplusplus
}
#endif

#endif // FOCUSCORE_H