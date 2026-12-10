package app.hapi.companion.feature.chat.blocks

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 音频卡同一时刻只放一条（2026-12-10）。
 *
 * 真机现象：多张音频卡各自播放、互不感知，点第二张第一张还在响。
 * 这里锁住协调器的语义：抢占会暂停上一条，自己重复 take 不会暂停自己，
 * 非持有者 release 不影响当前持有者。
 */
class AudioPlaybackFocusTest {
    private val ownerA = Any()
    private val ownerB = Any()

    @After
    fun tearDown() {
        AudioPlaybackFocus.release(ownerA)
        AudioPlaybackFocus.release(ownerB)
    }

    @Test
    fun secondTakePausesFirst() {
        var pausedA = 0
        AudioPlaybackFocus.take(ownerA) { pausedA++ }
        AudioPlaybackFocus.take(ownerB) { }
        assertEquals(1, pausedA)
    }

    @Test
    fun sameOwnerTakeDoesNotPauseItself() {
        var pausedA = 0
        AudioPlaybackFocus.take(ownerA) { pausedA++ }
        AudioPlaybackFocus.take(ownerA) { pausedA++ }
        assertEquals(0, pausedA)
    }

    @Test
    fun releaseThenTakeDoesNotPause() {
        var pausedA = 0
        AudioPlaybackFocus.take(ownerA) { pausedA++ }
        AudioPlaybackFocus.release(ownerA)
        AudioPlaybackFocus.take(ownerB) { }
        assertEquals(0, pausedA)
    }

    @Test
    fun releaseByNonOwnerKeepsFocus() {
        var pausedA = 0
        AudioPlaybackFocus.take(ownerA) { pausedA++ }
        AudioPlaybackFocus.release(ownerB)
        AudioPlaybackFocus.take(ownerB) { }
        assertEquals(1, pausedA)
    }
}
