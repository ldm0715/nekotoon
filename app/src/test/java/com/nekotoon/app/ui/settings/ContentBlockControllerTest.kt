package com.nekotoon.app.ui.settings

import androidx.compose.ui.unit.dp
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.dto.BlockedUploader
import com.nekotoon.app.data.api.dto.ContentBlocks
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AccountUser
import com.nekotoon.app.data.repo.BlockEdit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentBlockControllerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val user = AccountUser(1L, "one", "", "")
    private val account = MutableStateFlow<AccountState>(AccountState.LoggedIn(user))
    private val initial = ContentBlocks(tags = listOf("old"))
    private var changes = 0
    private val notices = mutableListOf<String>()

    @After
    fun stop() = scope.cancel()

    @Test
    fun additionsTrimDeduplicateAndSkipOnlyTheMatchingGroup() {
        val rules = initial.copy(uploaders = listOf(BlockedUploader(7, "Alice")))
        val input = " Alice, old， A B、A B\r\n新标签，，"
        assertEquals(
            listOf("old", "A B", "新标签").map { BlockEdit.AddUploader(it) },
            rules.additions(BlockKind.UPLOADER, input),
        )
        assertEquals(
            listOf("Alice", "A B", "新标签").map { BlockEdit.AddTag(it) },
            rules.additions(BlockKind.TAG, input),
        )
        assertTrue(rules.additions(BlockKind.TAG, "old，， \n").isEmpty())
    }

    @Test
    fun twoColumnsRequireSpaceForBothCardsAndRespectFontScale() {
        assertFalse(blockGroupsFit(360.dp, 1f))
        assertFalse(blockGroupsFit(615.dp, 1f))
        assertTrue(blockGroupsFit(616.dp, 1f))
        assertTrue(blockGroupsFit(688.dp, 1f))
        assertFalse(blockGroupsFit(688.dp, 1.3f))
    }

    @Test
    fun removalWaitsForEachResponseAndRetainsOnlyRejectedItemsForRetry() {
        val rules = ContentBlocks(tags = listOf("A", "B", "C", "D"))
        val gate = CompletableDeferred<ContentBlocks>()
        val writes = mutableListOf<String>()
        var reject = true
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit is BlockEdit.RemoveTag) {
                writes += edit.tag
                if (edit.tag == "A") gate.await()
                if (edit.tag == "B" && reject) throw ApiException(1, "拒绝操作")
            }
            rules
        }, notices::add) { changes++ }
        controller.refresh()
        val batch = listOf("A", "B", "C", "A").map { BlockEdit.RemoveTag(it) }
        controller.submitBatch(batch)
        controller.submitBatch(batch)
        controller.refresh()
        assertEquals(listOf("A"), writes)
        assertEquals(rules, controller.state.value.rules)
        assertTrue(controller.state.value.busy)
        gate.complete(rules)
        val result = controller.state.value
        assertEquals(listOf("A", "B", "C"), writes)
        assertEquals(listOf("B", "D"), result.rules?.tags)
        assertEquals(listOf(BlockEdit.RemoveTag("B")), result.failedEdits)
        assertEquals(1, changes)
        assertEquals(1, notices.size)
        assertFalse(result.busy)
        reject = false
        controller.submitBatch(result.failedEdits)
        assertEquals(listOf("A", "B", "C", "B"), writes)
        assertEquals(listOf("D"), controller.state.value.rules?.tags)
        assertTrue(controller.state.value.failedEdits.isEmpty())
        assertNull(controller.state.value.editError)
        assertEquals(2, changes)
    }

    @Test
    fun networkFailureStopsWritesAndKeepsUnprocessedEntries() {
        val writes = mutableListOf<String>()
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit is BlockEdit.AddTag) {
                writes += edit.tag
                if (edit.tag == "B") throw java.io.IOException("offline")
            }
            initial
        }, notices::add) { changes++ }
        controller.refresh()
        val batch = initial.additions(BlockKind.TAG, "A,B,C")
        controller.submitBatch(batch)
        assertEquals(listOf("A", "B"), writes)
        assertEquals(batch.drop(1), controller.state.value.failedEdits)
        assertEquals(listOf("A", "old"), controller.state.value.rules?.tags)
        assertEquals(1, changes)
        assertEquals(1, notices.size)
    }

    @Test
    fun batchAddsResolveMissingUploaderIdsInOneReadAndRemoveByUid() {
        val users = listOf(BlockedUploader(8, "A"), BlockedUploader(9, "B"))
        var reads = 0
        val removed = mutableListOf<Long>()
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit is BlockEdit.RemoveUploader) removed += edit.uid
            if (edit == null && ++reads > 1) initial.copy(uploaders = users) else initial
        }, notices::add) { changes++ }
        controller.refresh()
        controller.submitBatch(initial.additions(BlockKind.UPLOADER, "A,B"))
        assertEquals(2, reads)
        assertEquals(users.reversed(), controller.state.value.rules?.uploaders)
        controller.submitBatch(users.map { BlockEdit.RemoveUploader(it.uid) })
        assertEquals(listOf(8L, 9L), removed)
        assertEquals(initial, controller.state.value.rules)
        assertEquals(2, changes)
    }

    @Test
    fun rejectedUploadersStayInTheRetryListWithoutResendingSuccessfulOnes() {
        val writes = mutableListOf<String>()
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit is BlockEdit.AddUploader) {
                writes += edit.name
                if (edit.name == "missing") throw ApiException(1, "无此用户")
                ContentBlocks(uploaders = listOf(BlockedUploader(writes.size.toLong(), edit.name)))
            } else initial
        }, notices::add) { changes++ }
        controller.refresh()
        controller.submitBatch(initial.additions(BlockKind.UPLOADER, "A,missing,B"))
        assertEquals(listOf("A", "missing", "B"), writes)
        val result = controller.state.value
        assertEquals(listOf("B", "A"), result.rules?.uploaders?.map { it.name })
        assertEquals(listOf(BlockEdit.AddUploader("missing")), result.failedEdits)
        assertEquals(1, changes)
        assertEquals(1, notices.size)
    }

    @Test
    fun limitsApplyToTheUpdatedListAndUnresolvedIdsAreNeverSent() {
        val almostFull = ContentBlocks(
            uploaders = listOf(BlockedUploader(name = "pending")),
            tags = List(ContentBlocks.MAX_TAGS - 1) { "tag$it" },
        )
        val writes = mutableListOf<BlockEdit>()
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit != null) writes += edit
            almostFull
        }, notices::add) { changes++ }
        controller.refresh()
        controller.submitBatch(almostFull.additions(BlockKind.TAG, "A,B"))
        assertEquals(ContentBlocks.MAX_TAGS, controller.state.value.rules?.tags?.size)
        assertEquals(listOf(BlockEdit.AddTag("B")), controller.state.value.failedEdits)
        controller.submitBatch(listOf(BlockEdit.RemoveUploader(0)))
        assertEquals(listOf(BlockEdit.AddTag("A")), writes)
        assertEquals(1, changes)
    }

    @Test
    fun rateLimitStopsTheBatchWithoutDiscardingTheRemainingTags() {
        var writes = 0
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit != null) {
                writes++
                throw ApiException(429, "请稍后重试")
            }
            initial
        }, notices::add) { changes++ }
        val edits = initial.additions(BlockKind.TAG, "A,B,C")
        controller.refresh()
        controller.submitBatch(edits)
        assertEquals(1, writes)
        assertEquals(edits, controller.state.value.failedEdits)
        assertEquals(0, changes)
        assertFalse(controller.state.value.busy)
    }

    @Test
    fun switchingAccountStopsRemainingBatchRequests() {
        val gate = CompletableDeferred<ContentBlocks>()
        val writes = mutableListOf<Long>()
        val controller = ContentBlockController(scope, account, { uid, edit ->
            if (edit != null) {
                writes += uid
                gate.await()
            }
            if (uid == user.uid) initial else ContentBlocks()
        }, notices::add) { changes++ }
        controller.refresh()
        controller.submitBatch(initial.additions(BlockKind.TAG, "A,B"))
        account.value = AccountState.LoggedIn(user.copy(uid = 2))
        controller.refresh()
        gate.complete(initial)
        assertEquals(listOf(1L), writes)
        assertEquals(ContentBlocks(), controller.state.value.rules)
        assertTrue(notices.isEmpty())
        assertEquals(0, changes)
    }

    @Test
    fun onlyServerConfirmedEditsReplaceRulesAndRefreshLists() {
        var calls = 0
        var serverRules = initial
        val pending = CompletableDeferred<ContentBlocks>()
        val controller = ContentBlockController(scope, account, { _, edit ->
            calls++
            when (edit) {
                null -> serverRules
                is BlockEdit.AddUploader -> throw ApiException(1, "无此用户")
                else -> pending.await()
            }
        }, notices::add) { changes++ }
        controller.refresh()
        controller.submit(BlockEdit.AddTag("old"))
        assertEquals(1, calls)
        controller.submit(BlockEdit.AddUploader("bad"))
        assertEquals("无此用户", controller.state.value.editError)
        assertEquals(initial, controller.state.value.rules)
        assertEquals(listOf("添加屏蔽失败，已屏蔽该标签", "添加屏蔽失败，无此用户"), notices)
        notices.clear()
        assertEquals(0, changes)
        controller.submit(BlockEdit.AddTag("new"))
        controller.submit(BlockEdit.AddTag("new"))
        controller.refresh()
        assertEquals(3, calls)
        assertTrue(controller.state.value.busy)
        assertTrue(notices.isEmpty())
        val result = ContentBlocks(tags = listOf("old", "new"))
        serverRules = result
        pending.complete(result)
        controller.loadIfNeeded()
        assertEquals(3, calls)
        assertEquals(listOf("已屏蔽标签「new」"), notices)
        assertEquals(listOf("new", "old"), controller.state.value.rules?.tags)
        assertFalse(controller.state.value.busy)
        assertNull(controller.state.value.editError)
        assertEquals(1, changes)
        serverRules = initial
        controller.refresh()
        assertEquals(2, changes)
        controller.refresh()
        assertEquals(2, changes)
        assertEquals(1, notices.size)
    }

    @Test
    fun allEditsUseReturnedListsAndOnlyLoadOncePerAccount() {
        val uploader = BlockedUploader(7, "user")
        val edited = initial.copy(uploaders = listOf(uploader))
        var reads = 0
        var writes = 0
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit != null) writes++
            when (edit) {
                null -> {
                    reads++
                    initial
                }
                is BlockEdit.AddUploader -> edited
                is BlockEdit.RemoveUploader -> initial
                is BlockEdit.RemoveTag -> ContentBlocks()
                is BlockEdit.AddTag -> initial
            }
        }, notices::add) { changes++ }
        controller.loadIfNeeded()
        controller.submit(BlockEdit.AddUploader("user"))
        assertEquals(edited, controller.state.value.rules)
        controller.submit(BlockEdit.RemoveUploader(uploader.uid))
        assertEquals(initial, controller.state.value.rules)
        controller.submit(BlockEdit.RemoveTag("old"))
        assertEquals(ContentBlocks(), controller.state.value.rules)
        controller.loadIfNeeded()
        controller.submit(BlockEdit.AddTag("old"))
        assertEquals(initial, controller.state.value.rules)
        assertEquals(1, reads)
        assertEquals(4, writes)
        assertEquals(4, changes)
        assertEquals(4, controller.state.value.saved)
        assertEquals(
            listOf("已屏蔽投稿者「user」", "已解除对投稿者「user」的屏蔽", "已解除对标签「old」的屏蔽", "已屏蔽标签「old」"),
            notices,
        )
        account.value = AccountState.LoggedIn(user.copy(uid = 2L))
        controller.loadIfNeeded()
        assertEquals(2, reads)
    }

    @Test
    fun staleWriteShowsUploaderBeforeUidLookupAndLateLookupCannotUndoEdits() {
        val existing = BlockedUploader(5, "existing")
        val added = BlockedUploader(9, "new")
        val before = initial.copy(uploaders = listOf(existing))
        val lookup = CompletableDeferred<ContentBlocks>()
        var reads = 0
        val controller = ContentBlockController(scope, account, { _, edit ->
            when {
                edit != null -> before
                ++reads == 1 -> before
                else -> lookup.await()
            }
        }, notices::add) { changes++ }
        controller.loadIfNeeded()
        controller.submit(BlockEdit.AddUploader(" new "))
        assertEquals(listOf("new", "existing"), controller.state.value.rules?.uploaders?.map { it.name })
        assertTrue(controller.state.value.resolvingUids)
        assertFalse(controller.state.value.busy)
        assertEquals("已屏蔽投稿者「new」", notices.single())
        controller.submit(BlockEdit.RemoveTag("old"))
        controller.submit(BlockEdit.RemoveUploader(existing.uid))
        lookup.complete(before.copy(uploaders = listOf(existing, added)))
        assertEquals(ContentBlocks(uploaders = listOf(added)), controller.state.value.rules)
        assertFalse(controller.state.value.resolvingUids)
        assertEquals(2, reads)
        assertEquals(3, changes)
        controller.submit(BlockEdit.RemoveUploader(added.uid))
        assertEquals(ContentBlocks(), controller.state.value.rules)
    }

    @Test
    fun missingUploaderInBothResponsesNeverClearsNameOrOtherRules() {
        var reads = 0
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit != null) ContentBlocks() else when (++reads) {
                1, 2 -> initial
                3 -> throw java.io.IOException("offline")
                else -> ContentBlocks(uploaders = listOf(BlockedUploader(19, "user")))
            }
        }, notices::add) { changes++ }
        controller.loadIfNeeded()
        controller.submit(BlockEdit.AddUploader("user"))
        assertEquals("user", controller.state.value.rules?.uploaders?.single()?.displayName)
        assertFalse(controller.state.value.resolvingUids)
        controller.resolveUploaderIds()
        assertEquals("user", controller.state.value.rules?.uploaders?.single()?.displayName)
        controller.resolveUploaderIds()
        assertEquals(19L, controller.state.value.rules?.uploaders?.single()?.uid)
        controller.submit(BlockEdit.AddTag("other"))
        assertEquals(listOf("other", "old"), controller.state.value.rules?.tags)
        assertEquals(19L, controller.state.value.rules?.uploaders?.single()?.uid)
        assertEquals(4, reads)
        assertEquals(2, changes)
    }

    @Test
    fun failedRemovalAndManualRefreshKeepLastConfirmedList() {
        var reads = 0
        val controller = ContentBlockController(scope, account, { _, edit ->
            if (edit != null) throw ApiException(1, "操作失败")
            if (++reads > 1) throw java.io.IOException("offline")
            initial
        }, notices::add) { changes++ }
        controller.loadIfNeeded()
        controller.submit(BlockEdit.RemoveTag("old"))
        assertEquals("解除屏蔽失败，操作失败", notices.single())
        assertEquals("操作失败", controller.state.value.editError)
        assertFalse(controller.state.value.busy)
        assertEquals(initial, controller.state.value.rules)
        assertEquals(0, controller.state.value.saved)
        controller.refresh()
        assertTrue(notices.last().startsWith("刷新屏蔽名单失败"))
        assertNull(controller.state.value.error)
        assertEquals(initial, controller.state.value.rules)
        assertEquals(0, changes)
    }

    @Test
    fun ignoresGuestRequestsAndDiscardsResponsesAfterSwitchingUsers() {
        val pending = CompletableDeferred<ContentBlocks>()
        var calls = 0
        val controller = ContentBlockController(scope, account, { uid, _ ->
            calls++
            if (uid == 1L) pending.await() else ContentBlocks()
        }, notices::add) { changes++ }
        account.value = AccountState.LoggedOut
        controller.refresh()
        assertEquals(0, calls)
        account.value = AccountState.LoggedIn(user)
        controller.refresh()
        account.value = AccountState.LoggedIn(user.copy(uid = 2))
        assertNull(controller.state.value.rules)
        controller.refresh()
        pending.complete(initial)
        assertEquals(2L, controller.state.value.uid)
        assertEquals(ContentBlocks(), controller.state.value.rules)
        assertEquals(0, changes)
        account.value = AccountState.LoggedOut
        assertNull(controller.state.value.rules)
    }
}
