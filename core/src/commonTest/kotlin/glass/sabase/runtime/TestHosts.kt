package glass.sabase.runtime

import glass.sabase.bridge.GlassCommands
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class FakeLink : GlassLink {
    override val status = MutableStateFlow(GlassLinkStatus(null, connected = false, paused = false))

    fun set(commands: GlassCommands?, paused: Boolean = false) {
        status.value = GlassLinkStatus(commands, commands != null, paused)
    }
}

object TestHosts {
    fun host(
        fs: FakeFileSystem = FakeFileSystem(),
        extensions: List<SabaseExtension> = emptyList(),
        link: GlassLink = FakeLink(),
        scope: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
    ): SabaseHost {
        var t = 0L
        return SabaseHost(
            platform = "test",
            fileSystem = fs,
            dataDir = "/data".toPath(),
            link = link,
            connection = null,
            extensions = extensions,
            scope = scope,
            clock = { t++ },
        )
    }
}
