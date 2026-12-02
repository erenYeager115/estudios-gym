package com.estudiosgym.app.domain

import java.text.Normalizer

private val TAG = Regex("<[^>]*>")
private val SPACES = Regex("\\s+")
private val MARKS = Regex("\\p{M}+")

fun stripTags(html: String): String = html
    .replace(TAG, " ")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
    .replace("&nbsp;", " ").replace("&amp;", "&")
    .replace(SPACES, " ")
    .trim()

/** Minúsculas y sin tildes, para buscar. */
fun normalize(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(MARKS, "")
