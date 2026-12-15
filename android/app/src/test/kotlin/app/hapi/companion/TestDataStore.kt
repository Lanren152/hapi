package app.hapi.companion

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import java.io.File
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/**
 * Windows-safe Preferences DataStore helper for JVM unit tests.
 *
 * `PreferenceDataStoreFactory.createWithPath` in datastore-preferences 1.1.7 still
 * delegates to `FileStorage` (`File.renameTo`), which fails on Windows whenever
 * the target file already exists (2nd+ write throws `IOException` at
 * `FileStorage.kt:121`). Using `DataStoreFactory.create` with `OkioStorage`
 * (`FileSystem.SYSTEM.atomicMove` -> `Files.move(..., REPLACE_EXISTING)`) avoids
 * `FileStorage` while preserving real disk persistence and cold-start reload.
 */
internal fun createTestPreferencesDataStore(
    scope: CoroutineScope,
    produceFile: () -> File,
): DataStore<Preferences> = DataStoreFactory.create(
    storage = OkioStorage(
        fileSystem = FileSystem.SYSTEM,
        serializer = PreferencesSerializer,
        producePath = { produceFile().toOkioPath() },
    ),
    scope = scope,
)
