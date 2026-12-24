package com.manjul.glance.integration.cashew

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.manjul.glance.feature.pocket.Draft
import java.security.MessageDigest

/** Opens the installed Cashew app, and only that app. Nothing here can reach a browser. */
class Cashew(private val context: Context) {
    enum class Status { READY, MISSING, UNKNOWN_SIGNER }

    fun status(trustedSigner: String?): Status {
        val signer = signer() ?: return Status.MISSING
        return if (signer in OFFICIAL_SIGNERS || signer == trustedSigner) Status.READY else Status.UNKNOWN_SIGNER
    }

    /** SHA-256 of the current signing certificate, or null if Cashew is not installed. */
    fun signer(): String? = try {
        val info = context.packageManager.getPackageInfo(CashewLink.PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
        info.signingInfo?.apkContentsSigners?.firstOrNull()?.let { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** True once Android has started Cashew. That says nothing about whether the expense was saved. */
    fun handOver(activity: Activity, draft: Draft, instant: Boolean): Boolean {
        val parameters = CashewLink.parameters(draft) ?: return false
        val uri = Uri.Builder().scheme("https").authority(CashewLink.HOST)
            .appendPath(if (instant) CashewLink.INSTANT_PATH else CashewLink.FORM_PATH)
        for ((name, value) in parameters) uri.appendQueryParameter(name, value)
        return start(activity, Intent(Intent.ACTION_VIEW, uri.build()).addCategory(Intent.CATEGORY_BROWSABLE))
    }

    /** Names Cashew's activity: a bare MAIN/LAUNCHER intent only finds activities that declare CATEGORY_DEFAULT, and Cashew's doesn't. */
    fun open(activity: Activity): Boolean =
        context.packageManager.getLaunchIntentForPackage(CashewLink.PACKAGE)?.let { start(activity, it) } ?: false

    private fun start(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent.setPackage(CashewLink.PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private companion object {
        val OFFICIAL_SIGNERS = setOf(
            // Google Play, as published in cashewapp.web.app/.well-known/assetlinks.json
            "c2b0af8af0d34c13301125bf7ebac02b01ad1e79d4965ed750ad3e01a81ffb66",
            // APKs from github.com/jameskokoska/Cashew/releases
            "dafbb7b44d196d980cb149f86c7b38b4d05de4960e1a373d8927ae563a779ab6",
        )
    }
}
