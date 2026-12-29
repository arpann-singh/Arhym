package com.opentune.i18n

object Tr {
    fun f(template: String, vararg args: Any?): String {
        var out = template
        args.forEachIndexed { i, a -> out = out.replace("{$i}", a?.toString().orEmpty()) }
        return out
    }

    fun t(key: String, vararg args: Any?): String = f(key, *args)
}
