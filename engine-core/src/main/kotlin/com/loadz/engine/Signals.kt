package com.loadz.engine

/**
 * The two control-flow signals a download raises instead of a failure.
 *
 * They are not errors: a pause or a cancel is the user's own instruction travelling back up the
 * stack, and the queue must not record either one as a failed task. They live here, next to the
 * contracts, because every provider raises and catches them, including the ones with no Android
 * in them.
 */
class PausedSignalException : Exception("Download paused")

class CancelledSignalException : Exception("Download cancelled")
