package app.hapi.protocol.wire

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 183 真机「日程加载失败」回归：hub 的 Windows `lastResult` 可能是
 * 2147946720（0x80070021，超过 Int.MAX_VALUE）。Int 反序列化会抛异常，
 * 整个 `GET /api/schedules` 响应都解不出来。这里钉住：
 *  - lastResult 用 Long 接得住大值；
 *  - weekdays 是字符串 `"1,3,5"`；
 *  - externalId 带反斜杠；
 *  - `action` 字段缺失不影响解析；
 *  - lastResult 为 null 正常。
 */
class ScheduleParseTest {

    @Test
    fun decodesWindowsAndManualSchedulesFromTheRealHubShape() {
        val json = """
            {
              "serverNow": 1795459826064,
              "schedules": [
                {
                  "id": "96099ea4-593b-4e6a-9aa3-1e70ae18239f",
                  "namespace": "default",
                  "source": "windows",
                  "externalId": "\\HAPI Guard",
                  "title": "HAPI Guard",
                  "note": null,
                  "kind": "interval",
                  "atTime": null,
                  "weekdays": null,
                  "monthDay": null,
                  "intervalMs": 120000,
                  "timezone": "Asia/Shanghai",
                  "enabled": true,
                  "remindBeforeMin": 0,
                  "nextAt": 1795459825000,
                  "lastFiredAt": 1795459826064,
                  "lastRunAt": 1795459706000,
                  "lastResult": 2147946720,
                  "removedAt": null,
                  "updatedAt": 1795459826064
                },
                {
                  "id": "7be8ff4b-a9f6-4ea6-a484-b30aad4027fe",
                  "namespace": "default",
                  "source": "manual",
                  "externalId": null,
                  "title": "联调测试提醒",
                  "note": null,
                  "kind": "daily",
                  "atTime": "02:06",
                  "weekdays": null,
                  "monthDay": null,
                  "intervalMs": null,
                  "timezone": "Asia/Shanghai",
                  "enabled": true,
                  "remindBeforeMin": 0,
                  "nextAt": 1795543560000,
                  "lastFiredAt": 1795457160049,
                  "lastRunAt": null,
                  "lastResult": null,
                  "removedAt": null,
                  "updatedAt": 1795457160049
                },
                {
                  "id": "3554825a-7046-47c4-8cf7-de2ec9733d56",
                  "namespace": "default",
                  "source": "windows",
                  "externalId": "\\SoftLanding\\S-1-5-21-1663467060\\WeeklyScan",
                  "title": "WeeklyScan",
                  "note": null,
                  "kind": "weekly",
                  "atTime": "09:00",
                  "weekdays": "1,3,5",
                  "monthDay": null,
                  "intervalMs": null,
                  "timezone": "Asia/Shanghai",
                  "enabled": false,
                  "remindBeforeMin": 15,
                  "nextAt": 1795624800000,
                  "lastRunAt": 1795459706000,
                  "lastResult": 0,
                  "removedAt": null,
                  "updatedAt": 1795459826064
                }
              ]
            }
        """.trimIndent()

        val response = HapiJson.decodeFromString<SchedulesResponse>(json)

        assertEquals(1795459826064L, response.serverNow)
        assertEquals(3, response.schedules.size)

        val windows = response.schedules[0]
        assertEquals(Schedule.SOURCE_WINDOWS, windows.source)
        assertEquals("\\HAPI Guard", windows.externalId)
        assertEquals(120000L, windows.intervalMs)
        assertEquals(2147946720L, windows.lastResult)

        val manual = response.schedules[1]
        assertEquals(Schedule.SOURCE_MANUAL, manual.source)
        assertEquals("02:06", manual.atTime)
        assertNull(manual.lastResult)
        assertEquals(emptyList(), manual.weekdayList)

        val weekly = response.schedules[2]
        assertEquals("\\SoftLanding\\S-1-5-21-1663467060\\WeeklyScan", weekly.externalId)
        assertEquals(listOf(1, 3, 5), weekly.weekdayList)
        assertEquals(false, weekly.enabled)
        assertEquals(0L, weekly.lastResult)
    }
}
