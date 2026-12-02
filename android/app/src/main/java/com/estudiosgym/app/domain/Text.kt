package com.estudiosgym.app.domain

import java.text.Normalizer

// Solo etiquetas reales (<p>, </h4>, <br/>): un "<" seguido de número o espacio es texto.
private val TAG = Regex("</?[A-Za-z][^<>]*>")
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
