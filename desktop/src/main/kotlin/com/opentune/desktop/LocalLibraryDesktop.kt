package com.opentune.desktop

import com.opentune.data.model.Song
import java.awt.Component
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetDropEvent
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Windows local music folder scanner, file-metadata reader, and Drag & Drop handler.
 * Stores user-selected folders in SharedPreferences and deduplicates tracks by canonical path.
 */
internal object LocalLibraryDesktop {
    private val EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "alac", "aiff")
    private val SEP = "\u001F"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { appContext.getSharedPreferences("local_music", android.content.Context.MODE_PRIVATE) }

    private val _folders = MutableStateFlow<List<String>>(emptyList())
    val folders: StateFlow<List<String>> = _folders.asStateFlow()

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _dragging = MutableStateFlow(false)
    val dragging: StateFlow<Boolean> = _dragging.asStateFlow()

    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        val saved = prefs.getString("folders", null)
            ?.split(SEP)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && File(it).isDirectory }
            .orEmpty()
        val initial = if (saved.isNotEmpty()) {
            saved
        } else {
            val userMusic = File(System.getProperty("user.home"), "Music")
            if (userMusic.isDirectory) listOf(userMusic.absolutePath) else emptyList()
        }
        _folders.value = initial.distinct()
        rescan()
    }

    fun addFolder(path: String) {
        val dir = File(path)
        if (!dir.isDirectory) return
        val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        val next = (_folders.value + canonical).distinct()
        if (next != _folders.value) {
            _folders.value = next
            saveFolders()
            rescan()
        }
    }

    fun removeFolder(path: String) {
        val next = _folders.value.filterNot { it.equals(path, ignoreCase = true) }
        _folders.value = next
        saveFolders()
        rescan()
    }

    fun pickAndAddFolder() {
        SwingUtilities.invokeLater {
            val chooser = JFileChooser().apply {
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                dialogTitle = "Select Music Folder for Arhym"
                File(System.getProperty("user.home"), "Music").takeIf { it.isDirectory }?.let { currentDirectory = it }
            }
            if (chooser.showOpenDialog(DesktopWindow.window) == JFileChooser.APPROVE_OPTION) {
                chooser.selectedFile?.absolutePath?.let(::addFolder)
            }
        }
    }

    fun rescan() {
        if (_scanning.value) return
        scope.launch {
            _scanning.value = true
            try {
                val seen = LinkedHashMap<String, Song>()
                for (folderPath in _folders.value) {
                    val root = File(folderPath)
                    if (!root.isDirectory) continue
                    root.walkTopDown()
                        .maxDepth(8)
                        .filter { it.isFile && it.extension.lowercase() in EXTENSIONS }
                        .forEach { f ->
                            val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                            seen.putIfAbsent(canon, songFromFile(f, canon))
                        }
                }
                _songs.value = seen.values.sortedBy { it.title.lowercase() }
            } finally {
                _scanning.value = false
            }
        }
    }

    fun isAudioFile(file: File): Boolean = file.isFile && file.extension.lowercase() in EXTENSIONS

    fun songFromFile(file: File, canonicalPath: String = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)): Song {
        val rawName = file.nameWithoutExtension.replace('_', ' ').trim()
        val cleanName = rawName.replace(Regex("^\\d{1,3}[.\\-\\s]+"), "").trim().ifEmpty { rawName }
        val parts = cleanName.split(" - ", limit = 2).map { it.trim() }.filter { it.isNotEmpty() }
        val artist = if (parts.size == 2) parts[0] else file.parentFile?.parentFile?.name?.takeIf { it.isNotBlank() } ?: "Local Artist"
        val title = if (parts.size == 2) parts[1] else cleanName.ifEmpty { file.name }
        val album = file.parentFile?.name?.takeIf { it.isNotBlank() } ?: "Local Music"
        return Song(
            videoId = "local:$canonicalPath",
            title = title,
            artist = artist,
            thumbnailUrl = null,
            albumName = album,
        )
    }

    private fun saveFolders() {
        runCatching { prefs.edit().putString("folders", _folders.value.joinToString(SEP)).apply() }
    }

    /** Installs native file & folder Drag-and-Drop onto the Compose window. */
    fun attachDropTarget(component: Component) {
        if (component.dropTarget != null) return
        DropTarget(component, DnDConstants.ACTION_COPY_OR_MOVE, object : java.awt.dnd.DropTargetAdapter() {
            override fun dragEnter(dtde: java.awt.dnd.DropTargetDragEvent) {
                if (dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    _dragging.value = true
                    dtde.acceptDrag(DnDConstants.ACTION_COPY_OR_MOVE)
                }
            }
            override fun dragExit(dte: java.awt.dnd.DropTargetEvent) {
                _dragging.value = false
            }
            override fun drop(dtde: DropTargetDropEvent) {
                _dragging.value = false
                runCatching {
                    dtde.acceptDrop(DnDConstants.ACTION_COPY_OR_MOVE)
                    val transferable = dtde.transferable
                    if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        @Suppress("UNCHECKED_CAST")
                        val files = transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                        handleDroppedFiles(files)
                        dtde.dropComplete(true)
                    } else {
                        dtde.dropComplete(false)
                    }
                }.onFailure {
                    runCatching { dtde.dropComplete(false) }
                }
            }
        }, true)
    }

    private fun handleDroppedFiles(files: List<File>) {
        if (files.isEmpty()) return
        scope.launch {
            val droppedSongs = mutableListOf<Song>()
            var importedFolders = 0
            for (f in files) {
                when {
                    f.isDirectory -> {
                        addFolder(f.absolutePath)
                        importedFolders++
                        f.walkTopDown()
                            .maxDepth(6)
                            .filter(::isAudioFile)
                            .forEach { audio -> droppedSongs += songFromFile(audio) }
                    }
                    isAudioFile(f) -> droppedSongs += songFromFile(f)
                }
            }
            if (droppedSongs.isNotEmpty()) {
                Player.playAll(droppedSongs.distinctBy { it.videoId }, 0)
            } else if (importedFolders > 0) {
                rescan()
            }
        }
    }
}

/**
 * Customizable Home screen section ordering, pinning, and visibility.
 */
internal object HomePrefs {
    enum class Section(val id: String, val label: String) {
        MOOD_CHIPS("mood_chips", "Mood quick-mix chips"),
        LOCAL_MUSIC("local_music", "Local music"),
        RECENTS("recents", "Recents"),
        TOP_PICKS("top_picks", "Top picks for you"),
        YTM_SHELVES("ytm_shelves", "Recommended shelves"),
        MOODS("moods", "Moods & genres"),
    }

    data class Config(
        val order: List<Section> = Section.entries,
        val pinned: Set<Section> = emptySet(),
        val hidden: Set<Section> = emptySet(),
    ) {
        /** Visible sections with pinned ones first, preserving user order. */
        val visibleOrdered: List<Section>
            get() {
                val vis = order.filterNot { it in hidden }
                return vis.filter { it in pinned } + vis.filterNot { it in pinned }
            }
    }

    private val prefs by lazy { appContext.getSharedPreferences("home_prefs", android.content.Context.MODE_PRIVATE) }
    private val _config = MutableStateFlow(load())
    val config: StateFlow<Config> = _config.asStateFlow()

    private fun load(): Config {
        val rawOrder = prefs.getString("order", null)
            ?.split(',')
            ?.mapNotNull { id -> Section.entries.firstOrNull { it.id == id } }
            .orEmpty()
        val fullOrder = (rawOrder + Section.entries).distinct()
        val pinned = prefs.getString("pinned", null)
            ?.split(',')
            ?.mapNotNull { id -> Section.entries.firstOrNull { it.id == id } }
            ?.toSet()
            .orEmpty()
        val hidden = prefs.getString("hidden", null)
            ?.split(',')
            ?.mapNotNull { id -> Section.entries.firstOrNull { it.id == id } }
            ?.toSet()
            .orEmpty()
        return Config(fullOrder, pinned, hidden)
    }

    private fun save(c: Config) {
        _config.value = c
        runCatching {
            prefs.edit()
                .putString("order", c.order.joinToString(",") { it.id })
                .putString("pinned", c.pinned.joinToString(",") { it.id })
                .putString("hidden", c.hidden.joinToString(",") { it.id })
                .apply()
        }
    }

    fun move(section: Section, delta: Int) {
        val cur = _config.value
        val list = cur.order.toMutableList()
        val idx = list.indexOf(section)
        if (idx < 0) return
        val target = (idx + delta).coerceIn(list.indices)
        if (target == idx) return
        list.add(target, list.removeAt(idx))
        save(cur.copy(order = list))
    }

    fun togglePin(section: Section) {
        val cur = _config.value
        val next = if (section in cur.pinned) cur.pinned - section else cur.pinned + section
        save(cur.copy(pinned = next))
    }

    fun toggleHidden(section: Section) {
        val cur = _config.value
        val next = if (section in cur.hidden) cur.hidden - section else cur.hidden + section
        save(cur.copy(hidden = next))
    }

    fun reset() = save(Config())
}
