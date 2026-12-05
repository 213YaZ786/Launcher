package com.yaz.launcher.core.update

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import java.security.MessageDigest
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowApplicationPackageManager

/**
 * Store installed with a signer for Settings' "Update by itself" tests: Robolectric's package manager
 * (ShadowPackageManager.installPackage) given a PackageInfo whose SigningInfo holds the signer (ShadowSigningInfo.setSignatures),
 * as Robolectric's own tests of signatures build them. Ported from Frontr's test helper of the same name:
 * https://github.com/213YaZ786/Frontr/blob/main/app/src/test/java/com/frontr/app/core/link/SignedPackages.kt
 * not ported: OTHER and digest (OurReaders' table of readers and its refusals: Launcher looks for Store alone)
 */
internal object SignedPackages {

    /** A signer of ours for the tests. Any bytes make a Signature; only their digest is compared. */
    val OURS = Signature(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))

    /** Installs [packageName] signed by [signers]. */
    fun install(packageName: String, vararg signers: Signature) {
        val signingInfo = Shadow.newInstanceOf(SigningInfo::class.java)
        shadowOf(signingInfo).setSignatures(arrayOf(*signers))
        val info = PackageInfo().apply {
            this.packageName = packageName
            this.signingInfo = signingInfo
            @Suppress("DEPRECATION")
            signatures = arrayOf(*signers)
            applicationInfo = ApplicationInfo().apply { this.packageName = packageName }
        }
        shadowOf(RuntimeEnvironment.getApplication().packageManager).installPackage(info)
    }

    /** Signs the app running the test with [signer], so a debug Store signed alike matches (checkSignatures). */
    fun signThisApp(context: Context, signer: Signature) {
        val signingInfo = Shadow.newInstanceOf(SigningInfo::class.java)
        shadowOf(signingInfo).setSignatures(arrayOf(signer))
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).apply {
            this.signingInfo = signingInfo
            @Suppress("DEPRECATION")
            signatures = arrayOf(signer)
        }
    }

    /** Grants this app the door of Store's [storePackage], as Android does once both are installed. */
    fun grantDoor(storePackage: String) {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("$storePackage.permission.DOOR")
    }
}

/**
 * PackageManager.hasSigningCertificate, which Robolectric leaves to a package service it does not have (the call fails):
 * whether the package's signers hold [certificate], as raw X.509 bytes or their SHA-256, the platform's
 * SigningDetails.hasCertificate
 * https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/content/pm/SigningDetails.java
 * on Robolectric's installed packages. Given to the tests through @Config(shadows), as Robolectric's custom shadows are.
 * Frontr's SigningPackageManager (same file as above).
 */
@Implements(className = "android.app.ApplicationPackageManager", isInAndroidSdk = false)
class SigningPackageManager : ShadowApplicationPackageManager() {

    @Implementation
    protected fun hasSigningCertificate(packageName: String, certificate: ByteArray, type: Int): Boolean {
        val info = runCatching {
            RuntimeEnvironment.getApplication().packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }.getOrNull() ?: return false
        val signers = info.signingInfo?.apkContentsSigners ?: return false
        return signers.any { signer ->
            when (type) {
                PackageManager.CERT_INPUT_SHA256 -> MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).contentEquals(certificate)
                PackageManager.CERT_INPUT_RAW_X509 -> signer.toByteArray().contentEquals(certificate)
                else -> false
            }
        }
    }
}
