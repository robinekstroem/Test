package se.norrsken.tv.desktop.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Det tunga som inte syns direkt: versionerna av filmerna, samlingarna,
 * tablån, TMDB-genomgången, startsidans rader när de räknas om. Det går på
 * två egna trådar med lägre prioritet (Android: bakgrund), så att menyerna,
 * animationerna och spelaren alltid går före — Shield har fyra kärnor, och
 * bilden behöver sina. Det tar lite längre tid, men appen känns inte seg
 * medan det pågår.
 */
object Bakgrund {
    private val count = AtomicInteger()

    val jobb: CoroutineDispatcher = Executors.newFixedThreadPool(2) { task ->
        Thread(task, "Bakgrund-${count.incrementAndGet()}").apply {
            isDaemon = true
            // Java 4 = Androids bakgrundsprioritet (nice 10); i Windows "under normal".
            priority = Thread.NORM_PRIORITY - 1
        }
    }.asCoroutineDispatcher()
}
