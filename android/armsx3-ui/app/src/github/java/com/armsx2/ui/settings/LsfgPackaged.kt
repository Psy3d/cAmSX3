package com.armsx2.ui.settings

import com.armsx2.Pasx2Application

/**
 * Whether Lossless Scaling frame generation can run at all in this APK.
 *
 * It needs libarmsx3_lsfg.so, built from 3rdparty/lsfg/lsfg-vk-android. That source is not in the
 * repository, so cAmSX3 builds ship without the library. The settings section, the pause-menu card
 * and the search rows were still shown, and importing Lossless.dll then failed with "Could not
 * read shaders". Every one of them checks this first and hides itself when the library is missing.
 * If a build ever bundles the library, they come back without any other change.
 *
 * Native libraries are extracted (jniLibs.useLegacyPackaging = true), so they can be found in
 * nativeLibraryDir.
 */
internal object LsfgPackaged {
    val present: Boolean by lazy {
        runCatching {
            val dir = Pasx2Application.appContext.applicationInfo.nativeLibraryDir
            java.io.File(dir, "libarmsx3_lsfg.so").exists()
        }.getOrDefault(false)
    }
}
