package com.stashista.core.domain

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup

/** Sample pages are small hand-written files in `src/test/resources/pages`. */
internal fun samplePage(name: String): String =
    checkNotNull(object {}.javaClass.getResourceAsStream("/pages/$name")) { "missing sample $name" }
        .readBytes().toString(Charsets.UTF_8)

/** Reads a sample page as if it came from [url], without a network. */
internal fun readSample(name: String, url: String = "https://shop.example/products/sample-item", success: Boolean = true): ScrapeResult =
    PageReader.readDocument(Jsoup.parse(samplePage(name), url), url.toHttpUrl(), success).result

internal fun readHtml(html: String, url: String = "https://shop.example/products/sample-item"): ScrapeResult =
    PageReader.readDocument(Jsoup.parse(html, url), url.toHttpUrl(), true).result
