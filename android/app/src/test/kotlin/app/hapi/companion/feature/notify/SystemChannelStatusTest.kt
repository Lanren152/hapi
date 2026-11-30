package app.hapi.companion.feature.notify

import android.app.NotificationManager
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 系统渠道关闭时的展示判定（2026-11-25）：App 总闸关、单条渠道关、渠道
 * 还没建出来，三种情况都要显示成「不可用」，并映射出正确的重要性标签。
 */
class SystemChannelStatusTest {

    @Test
    fun `app-level notifications off wins over every channel`() {
        val state = SystemChannelStatusLogic.from(
            appEnabled = false,
            importance = NotificationManager.IMPORTANCE_HIGH,
        )
        assertEquals(ChannelStatus.OFF, state.status)
    }

    @Test
    fun `a channel blocked in system settings shows off`() {
        val state = SystemChannelStatusLogic.from(
            appEnabled = true,
            importance = NotificationManager.IMPORTANCE_NONE,
        )
        assertEquals(ChannelStatus.OFF, state.status)
    }

    @Test
    fun `a channel that was never created shows missing`() {
        assertEquals(
            ChannelStatus.MISSING,
            SystemChannelStatusLogic.from(appEnabled = true, importance = null).status,
        )
    }

    @Test
    fun `app-level off wins even when the channel does not exist`() {
        assertEquals(
            ChannelStatus.OFF,
            SystemChannelStatusLogic.from(appEnabled = false, importance = null).status,
        )
    }

    @Test
    fun `importance is mapped to display labels`() {
        assertEquals(
            ChannelImportance.HIGH,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_HIGH).importance,
        )
        assertEquals(
            ChannelImportance.DEFAULT,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_DEFAULT).importance,
        )
        assertEquals(
            ChannelImportance.LOW,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_LOW).importance,
        )
        assertEquals(
            ChannelImportance.MIN,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_MIN).importance,
        )
        assertEquals(
            ChannelImportance.UNKNOWN,
            SystemChannelStatusLogic.from(true, 99).importance,
        )
    }

    @Test
    fun `enabled state is derived from the status`() {
        assertEquals(
            false,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_NONE).enabled,
        )
        assertEquals(
            true,
            SystemChannelStatusLogic.from(true, NotificationManager.IMPORTANCE_LOW).enabled,
        )
    }
}
