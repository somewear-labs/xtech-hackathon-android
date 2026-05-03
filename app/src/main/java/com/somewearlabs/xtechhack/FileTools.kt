package com.somewearlabs.xtechhack

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

object FileTools {
    fun getStyle(context: Context): String {
        val reader = BufferedReader(InputStreamReader(context.assets.open("style.json")))
        return reader.use { it.readText() }
    }
}
