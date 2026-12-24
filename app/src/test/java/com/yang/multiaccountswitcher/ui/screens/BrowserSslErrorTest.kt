package com.yang.multiaccountswitcher.ui.screens

import android.net.http.SslError
import com.yang.multiaccountswitcher.R
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserSslErrorTest {

    @Test
    fun sslErrorReasonRes_mapsAllKnownSslErrors() {
        assertEquals(R.string.browser_ssl_reason_expired, sslErrorReasonRes(SslError.SSL_EXPIRED))
        assertEquals(R.string.browser_ssl_reason_not_yet_valid, sslErrorReasonRes(SslError.SSL_NOTYETVALID))
        assertEquals(R.string.browser_ssl_reason_id_mismatch, sslErrorReasonRes(SslError.SSL_IDMISMATCH))
        assertEquals(R.string.browser_ssl_reason_untrusted, sslErrorReasonRes(SslError.SSL_UNTRUSTED))
        assertEquals(R.string.browser_ssl_reason_date_invalid, sslErrorReasonRes(SslError.SSL_DATE_INVALID))
        assertEquals(R.string.browser_ssl_reason_invalid, sslErrorReasonRes(SslError.SSL_INVALID))
        assertEquals(R.string.browser_ssl_reason_invalid, sslErrorReasonRes(null))
        assertEquals(R.string.browser_ssl_reason_invalid, sslErrorReasonRes(-1))
    }
}
