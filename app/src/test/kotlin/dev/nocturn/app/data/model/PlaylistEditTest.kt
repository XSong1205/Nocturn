package dev.nocturn.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Business-code wording for playlist mutations; covered without Android or network access. */
class PlaylistEditTest {
    @Test
    fun successMessageMentionsTheVerb() {
        assertEquals("已添加到歌单", PlaylistEditResult(success = true).userMessage())
        assertEquals("已收藏到歌单", PlaylistEditResult(success = true).userMessage(verb = "收藏"))
    }

    @Test
    fun duplicateTrackCodeExplainsWhyNothingChanged() {
        assertEquals(
            "这首歌已在歌单中，或暂时无法添加",
            PlaylistEditResult(success = false, code = 512).userMessage(),
        )
    }

    @Test
    fun playlistLimitAndSessionCodesGetSpecificCopy() {
        assertEquals("歌单歌曲数量已达上限", PlaylistEditResult(success = false, code = 502).userMessage())
        assertEquals("登录状态已过期，请重新登录", PlaylistEditResult(success = false, code = 401).userMessage())
    }

    @Test
    fun unknownCodesFallBackToAGenericMessage() {
        assertEquals("添加失败（999）", PlaylistEditResult(success = false, code = 999).userMessage())
    }
}
