package com.mahmoud.somimusic

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.zip.ZipFile

/**
 * One APK is for every phone, but a phone only ever reads its own processor's
 * libraries out of it. One that is missing for the other kind would go unnoticed
 * until somebody with such a phone wanted what it is for.
 */
@RunWith(AndroidJUnit4::class)
class NativeLibrariesTest {

    private val apk = InstrumentationRegistry.getInstrumentation().targetContext.applicationInfo.sourceDir

    /** What the APK holds, by processor. */
    private val libraries: Map<String, Set<String>> = ZipFile(apk).use { zip ->
        zip.entries().asSequence()
            .mapNotNull { LIBRARY.matchEntire(it.name)?.destructured }
            .groupBy({ (abi, _) -> abi }, { (_, name) -> name })
            .mapValues { (_, names) -> names.toSet() }
    }

    @Test
    fun everyKindOfPhoneGetsTheSameLibraries() {
        assertEquals(setOf("arm64-v8a", "armeabi-v7a"), libraries.keys)
        assertEquals(libraries["arm64-v8a"], libraries["armeabi-v7a"])
    }

    @Test
    fun thisPhoneCanLoadAllOfThem() {
        val abi = Build.SUPPORTED_ABIS.first { it in libraries }
        val refused = libraries.getValue(abi).mapNotNull { name ->
            runCatching { System.loadLibrary(name) }.exceptionOrNull()?.let { "$name: ${it.message}" }
        }
        assertEquals("Not loaded on $abi", emptyList<String>(), refused)
    }

    private companion object {
        val LIBRARY = Regex("""lib/([^/]+)/lib(.+)\.so""")
    }
}
