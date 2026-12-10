package app.hapi.companion.di

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 传输登记（2026-12-10）：自动选线路的速度切换据此避让下载/上传。
 * 这层只数「手上还有几个传输」，结束必须幂等——下载/上传路径里的 finally
 * 和取消分支都可能调 [TransferToken.end] 两次。
 */
class TransferRegistryTest {

    @Test
    fun `counting starts at zero and tracks concurrent transfers`() {
        val registry = TransferRegistry()
        assertEquals(0, registry.active.value)

        val first = registry.begin()
        val second = registry.begin()
        assertEquals(2, registry.active.value)

        first.end()
        assertEquals(1, registry.active.value)
        second.end()
        assertEquals(0, registry.active.value)
    }

    @Test
    fun `ending twice does not push the count negative`() {
        val registry = TransferRegistry()
        val token = registry.begin()

        token.end()
        token.end()

        assertEquals(0, registry.active.value)
    }

    @Test
    fun `out of order endings still land on zero`() {
        val registry = TransferRegistry()
        val a = registry.begin()
        val b = registry.begin()
        val c = registry.begin()

        b.end()
        a.end()
        c.end()

        assertEquals(0, registry.active.value)
    }
}
