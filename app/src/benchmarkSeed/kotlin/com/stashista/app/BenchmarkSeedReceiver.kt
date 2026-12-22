package com.stashista.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

/**
 * Fills the library with [COUNT] made-up links, each with a picture, so the speed tests have something to scroll (P2-18).
 * This file is compiled into the `benchmarkRelease` and `nonMinifiedRelease` builds only, so no shipped build has it.
 * Run it with: adb shell am broadcast -n com.stashista.app/.BenchmarkSeedReceiver
 * Running it twice adds nothing: known links are skipped.
 */
class BenchmarkSeedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as StashistaApplication).container
        val pending = goAsync()
        container.scope.launch {
            try {
                seed(container)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun seed(container: AppContainer) {
        val services = container.services
        val now = System.currentTimeMillis()
        val creators = (0 until CREATORS).map { n ->
            val app = SOCIAL_APPS[n % SOCIAL_APPS.size].lowercase()
            val handle = "maker$n"
            Creator("$app:$handle", app, handle, "Maker $n", "https://$app.example/$handle", updatedAt = now)
        }
        creators.forEach { services.creators.upsert(it) }
        val pictures = pictures(File(container.photosDir.parentFile, "bench_pictures"))
        (0 until COUNT).map { item(it, now, creators).copy(imageUrl = pictures[it % pictures.size]) }.chunked(500).forEach { services.links.addNew(it) }
    }

    /** [PICTURES] different photos on the phone itself, so Coil decodes real pictures and nothing is fetched. */
    private fun pictures(dir: File): List<String> {
        dir.mkdirs()
        val random = Random(1)
        val paint = Paint()
        return (0 until PICTURES).map { n ->
            val file = File(dir, "$n.jpg")
            if (!file.exists()) {
                val bitmap = Bitmap.createBitmap(1080, 1080, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                repeat(300) {
                    paint.color = random.nextInt() or -0x1000000
                    canvas.drawCircle(random.nextInt(1080).toFloat(), random.nextInt(1080).toFloat(), 20f + random.nextInt(120), paint)
                }
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                bitmap.recycle()
            }
            Uri.fromFile(file).toString()
        }
    }

    private fun item(i: Int, now: Long, creators: List<Creator>): LinkItem {
        val category = when (i % 10) {
            in 0..3 -> LinkCategory.PRODUCT
            in 4..6 -> LinkCategory.WEBSITE
            else -> LinkCategory.SOCIAL
        }
        val url = "https://site${i % 120}.example.com/${category.name.lowercase()}/item-$i"
        val app = SOCIAL_APPS[i % SOCIAL_APPS.size]
        val price = if (category != LinkCategory.PRODUCT) null else if (i % 2 == 0) "₹${1000 + i % 9000}" else "\$${10 + i % 90}.99"
        return LinkItem(
            url = url,
            canonicalKey = url,
            title = "Made-up ${category.name.lowercase()} number $i with a title long enough to wrap onto a second line",
            description = "Made-up description $i.",
            domain = "site${i % 120}.example.com",
            category = category,
            // A mix of default, nested and per-topic folders.
            folderPath = when (category) {
                LinkCategory.PRODUCT -> if (i % 3 == 0) "Shopping/Products" else "Shopping/Brand ${i % 25}"
                LinkCategory.WEBSITE -> "Websites/Topic ${i % 40}"
                LinkCategory.SOCIAL -> "Social/$app/Collection ${i % 15}"
            },
            socialApp = if (category == LinkCategory.SOCIAL) app else null,
            creatorId = if (category == LinkCategory.SOCIAL) creators[i % creators.size].id else null,
            price = price,
            originalPrice = if (price != null && i % 4 == 0) "$price+" else null,
            createdAt = now - i * 60_000L,
            updatedAt = now - i * 60_000L,
        )
    }

    private companion object {
        const val COUNT = 5_000
        const val CREATORS = 60
        const val PICTURES = 200
        val SOCIAL_APPS = listOf("Instagram", "YouTube", "X", "TikTok", "Reddit")
    }
}
