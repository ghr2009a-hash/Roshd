package com.roshd.app

import android.content.Context

object MiniAI {
    private fun parts(s: String) =
        s.replace('ي', 'ی').replace('ك', 'ک').filter { it.isLetterOrDigit() }
            .windowed(3).toSet()

    fun answer(c: Context, question: String): String? {
        val q = parts(question)
        val best = c.assets.open("qa.tsv").bufferedReader().readLines()
            .filter { '|' in it }
            .map { line ->
                val p = parts(line.substringBefore('|'))
                val score = (q intersect p).size.toDouble() / (q union p).size.coerceAtLeast(1)
                score to line.substringAfter('|')
            }
            .maxByOrNull { it.first }
        return best?.takeIf { it.first > 0.25 }?.second
    }
}
