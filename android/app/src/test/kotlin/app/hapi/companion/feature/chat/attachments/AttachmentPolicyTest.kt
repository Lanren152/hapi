package app.hapi.companion.feature.chat.attachments

import app.hapi.companion.feature.chat.attachments.AttachmentPolicy.Plan
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val MB = 1024L * 1024

/** Pure compression/sizing decisions (B-M3f) — the preparer defers to these. */
class AttachmentPolicyTest {

    // ------------------------------------------------------------- planFor --

    @Test
    fun `small files of any type keep their original bytes`() {
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/jpeg", 3 * MB))
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("application/pdf", 20 * MB))
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("text/plain", 10))
    }

    @Test
    fun `images over the 4MB threshold are compressed`() {
        assertEquals(Plan.CompressImage, AttachmentPolicy.planFor("image/jpeg", 5 * MB))
        assertEquals(Plan.CompressImage, AttachmentPolicy.planFor("image/heic", 12 * MB))
        assertEquals(Plan.CompressImage, AttachmentPolicy.planFor("image/webp", 4 * MB + 1))
        // Case-insensitive mime match.
        assertEquals(Plan.CompressImage, AttachmentPolicy.planFor("image/JPEG", 5 * MB))
    }

    @Test
    fun `PNG keeps its original bytes at any size`() {
        // 2026-12-10：PNG 是无损格式，重编码为 JPEG 会丢透明通道和像素精度。
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/png", 12 * MB))
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/PNG", 250 * MB))
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/apng", 50 * MB))
        assertEquals(
            Plan.KeepOriginal,
            AttachmentPolicy.planFor("image/png", AttachmentPolicy.MAX_UPLOAD_BYTES),
        )
        assertEquals(
            Plan.Reject,
            AttachmentPolicy.planFor("image/png", AttachmentPolicy.MAX_UPLOAD_BYTES + 1),
        )
        // 不解码，直读上限就是上传上限（超过 8 MB 走流式）。
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("image/png"))
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("image/apng"))
    }

    @Test
    fun `images at exactly the threshold stay original`() {
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/jpeg", 4 * MB))
    }

    @Test
    fun `oversized recompressible images are still compressed, not rejected`() {
        // Downscaling brings any camera photo far under the cap; the preparer
        // re-checks the compressed size against the upload contract.
        assertEquals(Plan.CompressImage, AttachmentPolicy.planFor("image/jpeg", 60 * MB))
    }

    @Test
    fun `oversized non-recompressible files are rejected`() {
        val overCap = (AttachmentPolicy.MAX_UPLOAD_MB + 1) * MB
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("application/zip", 51 * MB))
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("application/zip", 200 * MB))
        assertEquals(Plan.Reject, AttachmentPolicy.planFor("application/zip", overCap))
        assertEquals(Plan.Reject, AttachmentPolicy.planFor("video/mp4", overCap))
        // GIF recompression would drop animation — over-cap GIFs reject.
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/gif", 51 * MB))
        assertEquals(Plan.Reject, AttachmentPolicy.planFor("image/gif", overCap))
    }

    @Test
    fun `files at exactly the cap pass`() {
        assertEquals(
            Plan.KeepOriginal,
            AttachmentPolicy.planFor("application/zip", AttachmentPolicy.MAX_UPLOAD_BYTES),
        )
    }

    @Test
    fun `gifs under the cap keep original bytes regardless of size`() {
        assertEquals(Plan.KeepOriginal, AttachmentPolicy.planFor("image/gif", 30 * MB))
    }

    @Test
    fun `read cap allows oversized sources only for recompressible images`() {
        assertEquals(AttachmentPolicy.MAX_IMAGE_SOURCE_BYTES, AttachmentPolicy.readCapFor("image/jpeg"))
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("image/png"))
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("image/gif"))
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("video/mp4"))
        assertEquals(AttachmentPolicy.MAX_UPLOAD_BYTES, AttachmentPolicy.readCapFor("application/pdf"))
    }

    @Test
    fun `streaming threshold stays at the existing 8MB safety boundary`() {
        assertEquals(8 * MB, AttachmentPolicy.STREAM_SOURCE_THRESHOLD_BYTES)
    }

    // ------------------------------------------------------- bitmap sizing --

    @Test
    fun `sampleSizeFor picks the largest power of two keeping the longest edge above target`() {
        assertEquals(1, AttachmentPolicy.sampleSizeFor(1024, 768, 2048))
        assertEquals(1, AttachmentPolicy.sampleSizeFor(4000, 3000, 2048))
        // 8192/4 = 2048 — decoded edge lands exactly on target, never below it.
        assertEquals(4, AttachmentPolicy.sampleSizeFor(8192, 6144, 2048))
        assertEquals(8, AttachmentPolicy.sampleSizeFor(16384, 100, 2048))
        assertEquals(1, AttachmentPolicy.sampleSizeFor(0, 0, 2048))
    }

    @Test
    fun `scaledDimensions clamps the longest edge and preserves aspect`() {
        assertEquals(2048 to 1536, AttachmentPolicy.scaledDimensions(4096, 3072, 2048))
        assertEquals(1024 to 2048, AttachmentPolicy.scaledDimensions(2048, 4096, 2048))
        // Under the cap: untouched.
        assertEquals(640 to 480, AttachmentPolicy.scaledDimensions(640, 480, 2048))
        // Degenerate aspect never collapses to zero.
        assertEquals(2048 to 1, AttachmentPolicy.scaledDimensions(100_000, 10, 2048))
    }

    // ---------------------------------------------------------- filenames --

    @Test
    fun `compressedFilename swaps the extension to jpg`() {
        assertEquals("shot.jpg", AttachmentPolicy.compressedFilename("shot.png"))
        assertEquals("IMG_0001.jpg", AttachmentPolicy.compressedFilename("IMG_0001.HEIC"))
        assertEquals("photo.jpg", AttachmentPolicy.compressedFilename("photo.jpg"))
        assertEquals("archive.tar.jpg", AttachmentPolicy.compressedFilename("archive.tar.png"))
        assertEquals("noext.jpg", AttachmentPolicy.compressedFilename("noext"))
        // A leading dot is a hidden-file name, not an extension.
        assertEquals(".hidden.jpg", AttachmentPolicy.compressedFilename(".hidden"))
    }

    // ----------------------------------------------------------- data URLs --

    @Test
    fun `dataUrl and bytesFromDataUrl round-trip`() {
        val bytes = byteArrayOf(1, 2, 3, 4, 5)
        val url = AttachmentPolicy.dataUrl("image/jpeg", bytes)
        assertEquals("data:image/jpeg;base64,AQIDBAU=", url)
        assertContentEquals(bytes, AttachmentPolicy.bytesFromDataUrl(url))
    }

    @Test
    fun `web-authored data URLs parse regardless of mime`() {
        assertEquals("iVBORw0K", AttachmentPolicy.base64FromDataUrl("data:image/png;base64,iVBORw0K"))
    }

    @Test
    fun `non data URLs and malformed payloads return null`() {
        assertNull(AttachmentPolicy.base64FromDataUrl("https://example.com/a.png"))
        assertNull(AttachmentPolicy.base64FromDataUrl("data:image/png,plain"))
        assertNull(AttachmentPolicy.base64FromDataUrl("data:image/png;base64,"))
        assertNull(AttachmentPolicy.bytesFromDataUrl("data:image/png;base64,!!!not-base64!!!"))
    }
}
