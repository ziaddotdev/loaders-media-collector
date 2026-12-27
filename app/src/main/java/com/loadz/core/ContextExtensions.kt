package com.loadz.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/**
 * The Activity behind a Compose [Context].
 *
 * A screen that asks for `context as? Activity` gets null whenever the context has been wrapped,
 * which is what happens as soon as the app pins a language: [com.loadz.LocalizedAppWrapper] wraps
 * it in a ContextWrapper, the cast fails, and everything guarded behind it silently stops working
 * (full screen, orientation lock). Unwrapping first makes those paths work in both cases.
 */
fun Context.findActivity(): Activity? {
  var current: Context? = this
  while (current is ContextWrapper) {
    if (current is Activity) return current
    current = current.baseContext
  }
  return current as? Activity
}
