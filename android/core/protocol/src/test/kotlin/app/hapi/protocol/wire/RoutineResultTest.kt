package app.hapi.protocol.wire

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoutineResultTest {

    @Test
    fun decodesRoutineResultFromRunEnvelope() {
        val json = """
            {
              "runs": [
                {
                  "id": "run-1",
                  "scheduleId": "schedule-1",
                  "startedAt": 1796000000000,
                  "finishedAt": 1796000060000,
                  "status": "success",
                  "summary": "legacy summary",
                  "error": null,
                  "result": {
                    "v": 1,
                    "kind": "daily-report",
                    "title": "美气看板 · 晚间",
                    "status": "changed",
                    "generatedAt": "2026-11-30T18:35:00+08:00",
                    "conclusion": "周一早盘走弱，3.40 是多空分界",
                    "change": {
                      "changed": true,
                      "from": "3.491",
                      "to": "3.491",
                      "unit": "美元/百万英热",
                      "summary": "多空比 48/52 调到 45/55"
                    },
                    "reasons": [
                      {
                        "title": "天气模型转冷",
                        "detail": "GFS 236.7→275.1，ECMWF 282.6→302.8",
                        "tier": "model"
                      }
                    ],
                    "next": ["12-03 EIA 周度库存"],
                    "links": {
                      "report": "https://example.com/report",
                      "board": "http://100.94.162.30:8092/",
                      "source": "https://github.com/example/repo/commit/abc"
                    },
                    "outcome": "open"
                  }
                }
              ]
            }
        """.trimIndent()

        val response = HapiJson.decodeFromString<ScheduleRunsResponse>(json)
        val result = response.runs.single().result
        assertEquals(1, result?.v)
        assertEquals("daily-report", result?.kind)
        assertEquals(RoutineResultStatus.CHANGED, result?.status)
        assertEquals("3.491", result?.change?.from)
        assertEquals(RoutineResultTier.MODEL, result?.reasons?.single()?.tier)
        assertEquals(RoutineResultOutcome.OPEN, result?.outcome)
        assertEquals("https://example.com/report", result?.links?.report)
    }

    @Test
    fun legacyRunWithoutResultKeepsSummary() {
        val json = """
            {
              "runs": [
                {
                  "id": "run-old",
                  "startedAt": 1796000000000,
                  "status": "success",
                  "summary": "legacy summary"
                }
              ]
            }
        """.trimIndent()

        val run = HapiJson.decodeFromString<ScheduleRunsResponse>(json).runs.single()
        assertNull(run.result)
        assertEquals("legacy summary", run.summary)
    }
}
