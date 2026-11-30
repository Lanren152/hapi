package app.hapi.companion.feature.schedule

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 206：功能命名与文案资源一致性。
 *
 * 纯 JVM 测试直接读 res XML（不依赖 Android 资源加载）。从 app 模块目录向上
 * 查找，兼容 Gradle 在不同工作目录下运行单测。
 */
class ScheduleNamingResourcesTest {

    private fun resFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val direct = File(dir, "src/main/res/$relative")
            if (direct.isFile) return direct
            val nested = File(dir, "app/src/main/res/$relative")
            if (nested.isFile) return nested
            dir = dir.parentFile
        }
        error("resource file not found: $relative")
    }

    private fun strings(relative: String): Map<String, String> {
        val text = resFile(relative).readText(Charsets.UTF_8)
        val regex = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        return regex.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun `feature and assistant naming are unified`() {
        val zh = strings("values-zh-rCN/strings.xml")
        val scheduleZh = strings("values-zh-rCN/strings_schedule.xml")
        val notificationsZh = strings("values-zh-rCN/strings_notifications.xml")

        assertEquals("自动化任务", zh.getValue("home_schedule"))
        assertEquals("自动化任务", zh.getValue("schedule_title"))
        assertEquals("任务助手", zh.getValue("schedule_butler_entry"))
        assertEquals("任务助手", zh.getValue("schedule_butler_title"))
        assertEquals("定时任务提醒", zh.getValue("channel_schedule_reminders"))
        assertEquals("定时任务失败", zh.getValue("channel_schedule_failures"))
        assertEquals("每日汇总", notificationsZh.getValue("channel_schedule_digest"))
        assertEquals("打开运行窗口", scheduleZh.getValue("schedule_open_run_window"))

        val marksZh = strings("values-zh-rCN/strings_session_marks.xml")
        assertEquals("管家", marksZh.getValue("session_mark_butler"))
        assertEquals("子窗口", marksZh.getValue("session_mark_task"))
        assertFalse(marksZh.getValue("session_mark_task").contains("运行窗口"))

        val scheduleValues = zh.filterKeys {
            it == "home_schedule" || it.startsWith("schedule_") || it.startsWith("channel_schedule")
        } + scheduleZh + notificationsZh.filterKeys {
            it.startsWith("settings_notify_schedule") || it.startsWith("channel_schedule")
        }
        scheduleValues.forEach { (name, value) ->
            assertFalse(value.contains("例程管家"), "old assistant name in $name")
            assertFalse(value.contains("任务管家"), "old assistant name in $name")
            assertFalse(value.contains("任务窗口"), "old window name in $name")
            assertFalse(value.contains("例程"), "old feature name in $name")
            assertFalse(value.contains("日程"), "old feature name in $name")
        }
    }

    @Test
    fun `new resource keys exist in every locale`() {
        val keys = listOf(
            "schedule_show_background_services",
            "schedule_group_background_services",
            "schedule_open_run_window",
            "schedule_type_windows",
            "schedule_type_report",
            "schedule_open_agent",
            "schedule_no_agent_bound",
            "schedule_action_group_danger",
            "schedule_routine_changed",
            "schedule_routine_unchanged",
            "schedule_routine_reasons",
            "schedule_routine_reasons_more",
            "schedule_routine_reasons_less",
            "schedule_routine_next",
            "schedule_routine_view_report",
            "schedule_routine_github",
            "schedule_routine_outcome_hit",
            "schedule_routine_outcome_miss",
            "schedule_routine_outcome_open",
            "schedule_routine_tier_official",
            "schedule_routine_tier_model",
            "schedule_routine_tier_media",
            "schedule_routine_tier_unknown",
        )
        listOf(
            "values/strings_schedule.xml",
            "values-zh-rCN/strings_schedule.xml",
            "values-ru/strings_schedule.xml",
        ).forEach { locale ->
            val values = strings(locale)
            keys.forEach { key ->
                assertTrue(values.containsKey(key), "missing $key in $locale")
            }
        }
    }
}
