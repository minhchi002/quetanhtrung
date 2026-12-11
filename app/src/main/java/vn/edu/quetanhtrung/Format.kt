package vn.edu.quetanhtrung

import android.content.Context
import android.text.format.Formatter

/** Short, locale-aware size such as "1.4 MB", the way the UI shows it everywhere. */
fun Context.formatFileSize(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)
