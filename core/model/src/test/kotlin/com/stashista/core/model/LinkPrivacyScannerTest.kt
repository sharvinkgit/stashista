package com.stashista.core.model

import com.stashista.core.model.PrivacyWarning.LOCAL_ADDRESS
import com.stashista.core.model.PrivacyWarning.SECRET_IN_URL
import kotlin.test.Test
import kotlin.test.assertEquals

/** SECURITY_PLAN 3.5, PHASE4_DESIGN 3. */
class LinkPrivacyScannerTest {

    private fun scan(expected: PrivacyWarning?, url: String) = assertEquals(expected, LinkPrivacyScanner.scan(url), url)

    @Test
    fun eachSecretWordInTheQueryIsFlagged() {
        listOf("token", "key", "apikey", "auth", "session", "sid", "code", "sig", "signature", "password", "otp", "invite", "jwt")
            .forEach { scan(SECRET_IN_URL, "https://a.com/x?$it=1") }
    }

    @Test
    fun namesAreSplitIntoWholeWords() {
        scan(SECRET_IN_URL, "https://a.com/?Token=1")
        scan(SECRET_IN_URL, "https://a.com/?access_token=1")
        scan(SECRET_IN_URL, "https://a.com/?api_key=1")
        scan(SECRET_IN_URL, "https://a.com/?apiKey=1")
        scan(SECRET_IN_URL, "https://a.com/?sessionId=1")
        scan(SECRET_IN_URL, "https://bucket.s3.amazonaws.com/f?X-Amz-Signature=ab")
        scan(SECRET_IN_URL, "https://bucket.s3.amazonaws.com/f?X-Amz-Credential=ab")
        scan(SECRET_IN_URL, "https://a.com/?invite-code=1")
    }

    @Test
    fun longerWordsAreNotFlagged() {
        scan(null, "https://a.com/?keyboard=1")
        scan(null, "https://a.com/v?codec=h264")
        scan(null, "https://a.com/?authors=2&page=3")
        scan(null, "https://a.com/?q=password") // values are not read, only names
        scan(null, "https://www.youtube.com/watch?v=abc&t=10")
    }

    @Test
    fun thePathIsOutOfScope() {
        scan(null, "https://a.com/auth/")
        scan(null, "https://docs.example/d/token/edit")
    }

    @Test
    fun theFragmentIsReadAsPairsAndWords() {
        scan(SECRET_IN_URL, "https://a.com/cb#access_token=x&state=1")
        scan(SECRET_IN_URL, "https://a.com/#invite")
        scan(SECRET_IN_URL, "https://a.com/#X-Amz-Credential=1")
        scan(null, "https://a.com/#chapter-2")
    }

    @Test
    fun theUserNamePartIsRead() {
        scan(SECRET_IN_URL, "https://token@a.com/")
        scan(SECRET_IN_URL, "https://me:hunter2@a.com/")
        scan(null, "https://asha@a.com/")
    }

    @Test
    fun localAddressesAreFlagged() {
        scan(LOCAL_ADDRESS, "http://192.168.1.4/")
        scan(LOCAL_ADDRESS, "http://[::1]/")
        scan(LOCAL_ADDRESS, "http://printer.local/")
        scan(LOCAL_ADDRESS, "http://localhost:8080/")
        scan(LOCAL_ADDRESS, "https://wiki.corp.internal/")
        scan(LOCAL_ADDRESS, "http://10.0.0.1/")
        scan(LOCAL_ADDRESS, "http://169.254.169.254/")
        scan(LOCAL_ADDRESS, "http://2130706433/") // 127.0.0.1 written as one number
        scan(LOCAL_ADDRESS, "http://[fe80::1]/")
        scan(LOCAL_ADDRESS, "http://[::ffff:192.168.0.1]/")
    }

    @Test
    fun publicAddressesAndNamesAreNot() {
        scan(null, "https://8.8.8.8/")
        scan(null, "https://[2606:4700::1111]/")
        scan(null, "https://localhost.example.com/")
        scan(null, "https://example.com/")
    }

    @Test
    fun unreadableTextIsNotFlagged() {
        scan(null, "not a link")
        scan(null, "")
    }

    @Test
    fun cleaningRemovesTrackersOnly() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc&t=10",
            LinkPrivacyScanner.cleanForSharing("https://www.youtube.com/watch?v=abc&si=xyz&t=10"),
        )
        assertEquals("https://shop.com/p?id=1", LinkPrivacyScanner.cleanForSharing("https://shop.com/p?id=1&utm_source=x&fbclid=y"))
        // no redirect unwrapping, unlike normalizeUrl
        val wrapped = "https://www.google.com/url?q=https://a.com/"
        assertEquals(wrapped, LinkPrivacyScanner.cleanForSharing(wrapped))
        assertEquals("https://A.com/x?b=1", LinkPrivacyScanner.cleanForSharing("https://A.com/x?b=1")) // untouched text
        assertEquals("not a link", LinkPrivacyScanner.cleanForSharing("not a link"))
    }
}
