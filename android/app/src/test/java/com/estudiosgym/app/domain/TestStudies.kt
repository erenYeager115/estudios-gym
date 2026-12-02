package com.estudiosgym.app.domain

import com.estudiosgym.app.data.model.Evidence
import com.estudiosgym.app.data.model.Links
import com.estudiosgym.app.data.model.Score
import com.estudiosgym.app.data.model.Study

fun testStudy(
    id: String,
    title: String = "Title $id",
    titleEs: String? = null,
    published: String = "2026-01-01",
    addedAt: String = "2026-12-01T00:00:00Z",
    addedVersion: Int = 1,
    categories: List<String> = listOf("general"),
    score: Int = 50,
    retracted: Boolean = false,
    authors: String = "",
    similar: List<String> = emptyList(),
    evidence: List<Evidence> = emptyList(),
) = Study(
    id = id, source = "MED", sourceId = id, title = title, titleEs = titleEs, authors = authors,
    published = published, addedVersion = addedVersion, addedAt = addedAt, categories = categories,
    design = "rct", retracted = retracted, score = Score(total = score),
    links = Links(web = "https://example.org/$id"), similar = similar, evidence = evidence,
)

fun evidence(
    otherId: String,
    verdict: String = "confirma",
    otherIsNewer: Boolean = true,
    highlight: Boolean = true,
    createdAt: String = "2026-12-02T00:00:00Z",
) = Evidence(otherId, verdict, "explicación", otherIsNewer, highlight, createdAt)
