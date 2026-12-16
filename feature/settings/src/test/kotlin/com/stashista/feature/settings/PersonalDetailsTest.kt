package com.stashista.feature.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.Failure
import com.stashista.core.model.FieldType
import com.stashista.core.model.Load
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalField
import com.stashista.core.model.fake.FakeAppServices
import com.stashista.core.model.fake.FakePersonalDetailsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h2400dp")
class PersonalDetailsTest {
    @get:Rule val rule = createComposeRule()

    // ---- logic ----
    @Test fun nextTypeIsTheFirstCommonOneNotUsedYet() {
        assertEquals(FieldType.NAME, suggestNextType(emptyList()))
        assertEquals(FieldType.PHONE, suggestNextType(sampleFields.take(1) + PersonalField(9, "Name", "x", FieldType.NAME)))
        val all = listOf(
            FieldType.NAME, FieldType.EMAIL, FieldType.PHONE, FieldType.ADDRESS,
            FieldType.CITY, FieldType.STATE, FieldType.ZIP, FieldType.COUNTRY,
        ).map { PersonalField(0, it.label, "x", it) }
        assertEquals(FieldType.TEXT, suggestNextType(all))
    }

    @Test fun labelFollowsTheTypeUnlessTheUserWroteOne() {
        assertEquals("Phone", labelAfterTypeChange("", FieldType.NAME, FieldType.PHONE))
        assertEquals("Phone", labelAfterTypeChange("full name", FieldType.NAME, FieldType.PHONE))
        assertEquals("GST number", labelAfterTypeChange("GST number", FieldType.NAME, FieldType.PHONE))
        assertEquals("", labelAfterTypeChange("Email", FieldType.EMAIL, FieldType.TEXT))
    }

    @Test fun blankLabelOrValueIsAProblem() {
        assertEquals(setOf(FieldProblem.LABEL_MISSING, FieldProblem.VALUE_MISSING), problemsOf(" ", ""))
        assertEquals(setOf(FieldProblem.VALUE_MISSING), problemsOf("Email", "  "))
        assertTrue(problemsOf("Email", "a").isEmpty())
    }

    @Test fun singleLineValuesLoseLineBreaksButAddressesKeepThem() {
        val phone = cleanField(PersonalField(0, " Phone ", " 1 \n 2 ", FieldType.PHONE))
        assertEquals("Phone", phone.label)
        assertEquals("1, 2", phone.value)
        assertEquals("1\n 2", cleanField(PersonalField(0, "A", " 1\n 2 ", FieldType.ADDRESS)).value)
    }

    // ---- view model ----
    @Test fun saveStoresACleanFieldAndRejectsABlankOne() = runBlocking {
        val repo = FakePersonalDetailsRepository()
        val vm = PersonalDetailsViewModel(FakeAppServices(personalDetails = repo))
        var saved = 0
        vm.save(PersonalField(0, "", "x", FieldType.TEXT)) { saved++ }
        vm.save(PersonalField(0, " Email ", " $FAKE_EMAIL ", FieldType.EMAIL)) { saved++ }
        val fields = waitFor(repo) { it.fields.isNotEmpty() }
        assertEquals(listOf("Email" to FAKE_EMAIL), fields.map { it.label to it.value })
        waitUntil { saved == 1 }
        assertEquals(1, saved)
    }

    @Test fun deleteRemovesTheRow() = runBlocking {
        val repo = FakePersonalDetailsRepository()
        sampleFields.forEach { repo.save(it.copy(id = 0)) }
        val vm = PersonalDetailsViewModel(FakeAppServices(personalDetails = repo))
        vm.delete(1)
        assertEquals(listOf("Phone"), waitFor(repo) { it.fields.size == 1 }.map { it.label })
    }

    @Test fun aFailedSaveShowsAReasonAndKeepsTheDraftOpen() = runBlocking {
        val vm = PersonalDetailsViewModel(FakeAppServices(personalDetails = FakePersonalDetailsRepository()))
        var saved = false
        vm.save(PersonalField(99, "Email", "x", FieldType.EMAIL)) { saved = true } // unknown id: NOT_FOUND
        waitUntil { vm.problem.value != null }
        assertEquals(Failure.NOT_FOUND, vm.problem.value)
        assertFalse(saved)
        vm.problemShown()
        assertNull(vm.problem.value)
    }

    // ---- screen (the editor is inline, so there is no dialog with a text field) ----
    private fun show(details: Load<PersonalDetails>, actions: PersonalDetailsActions = Recorder()) {
        rule.setContent { StashistaTheme { PersonalDetailsPage(details, null, actions, onBack = {}) } }
    }

    @Test fun valuesAreHiddenUntilShownAndHiddenAgain() {
        show(Load.Ready(PersonalDetails(sampleFields, 0)))
        rule.onNodeWithText(FAKE_EMAIL).assertDoesNotExist()
        rule.onNodeWithContentDescription("Show Email").performClick()
        rule.onNodeWithText(FAKE_EMAIL).assertIsDisplayed()
        rule.onNodeWithContentDescription("Hide Email").performClick()
        rule.onNodeWithText(FAKE_EMAIL).assertDoesNotExist()
    }

    @Test fun unreadableRowsAreCountedAndNeverCalledDeleted() {
        show(Load.Ready(PersonalDetails(emptyList(), 2)))
        rule.onNodeWithText("2 details could not be read. They are kept and were not deleted.").assertIsDisplayed()
    }

    @Test fun emptyStateOffersAddAndTheEditorSuggestsNameFirst() {
        show(Load.Ready(PersonalDetails(emptyList(), 0)))
        rule.onNodeWithText("No personal details yet").assertIsDisplayed()
        rule.onNodeWithText("Add field").performClick()
        rule.onNodeWithText("Type: Full name").assertIsDisplayed()
    }

    @Test fun savingBlankShowsBothMessagesAndStoresNothing() {
        val actions = Recorder()
        show(Load.Ready(PersonalDetails(sampleFields, 0)), actions)
        rule.onNodeWithText("Add field").performClick()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Enter a value").assertIsDisplayed()
        assertTrue(actions.saved.isEmpty())
    }

    @Test fun savingAFilledEditorSendsTheField() {
        val actions = Recorder()
        show(Load.Ready(PersonalDetails(emptyList(), 0)), actions)
        rule.onNodeWithText("Add field").performClick()
        rule.onNodeWithText("Value").performTextInput("Sample Person")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf(PersonalField(0, "Full name", "Sample Person", FieldType.NAME)), actions.saved)
    }

    @Test fun deleteAsksFirst() {
        val actions = Recorder()
        show(Load.Ready(PersonalDetails(sampleFields, 0)), actions)
        rule.onNodeWithContentDescription("Delete Phone").performClick()
        rule.onNodeWithText("Delete Phone?").assertIsDisplayed()
        assertTrue(actions.deleted.isEmpty())
        rule.onNodeWithText("Delete").performClick()
        assertEquals(listOf(2L), actions.deleted)
    }

    private class Recorder : PersonalDetailsActions {
        val saved = mutableListOf<PersonalField>()
        val deleted = mutableListOf<Long>()
        override fun save(field: PersonalField, onSaved: () -> Unit) { saved += field; onSaved() }
        override fun delete(id: Long) { deleted += id }
        override fun retry() = Unit
        override fun problemShown() = Unit
    }


    private suspend fun waitFor(repo: FakePersonalDetailsRepository, ok: (PersonalDetails) -> Boolean): List<PersonalField> {
        var d = repo.observe().first()
        settle { d = runBlocking { repo.observe().first() }; ok(d) }
        return d.fields
    }

    private suspend fun waitUntil(cond: () -> Boolean) = settle(cond)
}
