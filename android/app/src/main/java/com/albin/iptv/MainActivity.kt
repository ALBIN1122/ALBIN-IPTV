package com.albin.iptv

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var favourites: Favourites
    private lateinit var customSources: CustomSources
    private lateinit var updater: UpdateChecker
    private lateinit var categoryAdapter: CategoryAdapter
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var categoryList: RecyclerView
    private lateinit var channelList: RecyclerView
    private lateinit var status: TextView
    private lateinit var empty: TextView
    private lateinit var progress: ProgressBar
    private lateinit var search: EditText

    /** "★ Favourites", "All channels", then each group in playlist order. */
    private var groups: List<String> = emptyList()
    private var shown: List<Channel> = emptyList()
    private var selectedCategory = 1
    private var statusMessage = ""
    private var pendingCategory: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        favourites = Favourites(this)
        customSources = CustomSources(this)
        updater = UpdateChecker(this)
        selectedCategory = savedInstanceState?.getInt("category", 1) ?: 1

        categoryList = findViewById(R.id.categories)
        channelList = findViewById(R.id.channels)
        status = findViewById(R.id.status)
        empty = findViewById(R.id.empty)
        progress = findViewById(R.id.progress)
        search = findViewById(R.id.search)

        categoryAdapter = CategoryAdapter { position -> selectCategory(position) }
        categoryList.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        categoryList.adapter = categoryAdapter

        channelAdapter = ChannelAdapter(favourites, ::openChannel, ::toggleFavourite)
        val columns = (resources.configuration.screenWidthDp / 150).coerceAtLeast(2)
        channelList.layoutManager = GridLayoutManager(this, columns)
        channelList.adapter = channelAdapter

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = showChannels()
        })
        findViewById<View>(R.id.refresh).setOnClickListener { loadChannels() }
        findViewById<View>(R.id.add).setOnClickListener { showAddMenu() }

        if (showLastCrash()) return
        if (ChannelRepository.channels.isEmpty()) loadChannels() else showAll()
        updater.checkOnStart()
    }

    override fun onResume() {
        super.onResume()
        updater.onResume()
        // Favourites may have changed in the player.
        if (groups.isNotEmpty()) showChannels()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("category", selectedCategory)
    }

    private fun loadChannels() {
        progress.visibility = View.VISIBLE
        empty.visibility = View.GONE
        status.text = getString(R.string.loading)
        lifecycleScope.launch {
            val result = ChannelRepository.load(this@MainActivity)
            progress.visibility = View.GONE
            if (result == null) {
                statusMessage = ""
                status.text = ""
                empty.text = getString(R.string.load_failed)
                empty.visibility = View.VISIBLE
                return@launch
            }
            statusMessage = listOfNotNull(
                getString(R.string.offline_copy).takeIf { result.fromCache },
                getString(R.string.load_failed_some, result.failed.joinToString(", ")).takeIf { result.failed.isNotEmpty() },
            ).joinToString(" · ")
            showAll()
            // Put the TV remote's focus on the selected category.
            categoryList.scrollToPosition(selectedCategory)
            categoryList.post {
                categoryList.findViewHolderForAdapterPosition(selectedCategory)?.itemView?.requestFocus()
            }
        }
    }

    private fun showAll() {
        progress.visibility = View.GONE
        groups = listOf(getString(R.string.favourites), getString(R.string.all)) +
            ChannelRepository.channels.map { it.group }.distinct()
        pendingCategory?.let { wanted -> selectedCategory = groups.indexOf(wanted) }
        pendingCategory = null
        if (selectedCategory !in groups.indices) selectedCategory = 1
        categoryAdapter.items = groups
        categoryAdapter.selected = selectedCategory
        showChannels()
    }

    private fun selectCategory(position: Int) {
        if (position == RecyclerView.NO_POSITION) return
        selectedCategory = position
        categoryAdapter.selected = position
        showChannels()
        channelList.scrollToPosition(0)
    }

    private fun showChannels() {
        val all = ChannelRepository.channels
        val inCategory = when (selectedCategory) {
            0 -> all.filter { favourites.contains(it) }
            1 -> all
            else -> all.filter { it.group == groups.getOrNull(selectedCategory) }
        }
        val query = search.text.toString().trim()
        shown = if (query.isEmpty()) inCategory else inCategory.filter { it.name.contains(query, ignoreCase = true) }
        channelAdapter.items = shown

        val count = getString(R.string.channel_count, shown.size)
        status.text = if (statusMessage.isEmpty()) count else "$count · $statusMessage"
        empty.text = getString(R.string.no_channels)
        empty.visibility = if (shown.isEmpty() && all.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun openChannel(position: Int) {
        if (position !in shown.indices) return
        ChannelRepository.queue = shown
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, position))
    }

    private fun toggleFavourite(position: Int) {
        val channel = shown.getOrNull(position) ?: return
        if (channel.custom) {
            // Channels the user added can also be removed from here.
            AlertDialog.Builder(this)
                .setTitle(channel.name)
                .setItems(arrayOf(getString(R.string.toggle_favourite), getString(R.string.remove_channel))) { _, which ->
                    if (which == 0) flipFavourite(channel, position) else {
                        customSources.remove(setOf(channel.url))
                        Toast.makeText(this, R.string.removed, Toast.LENGTH_SHORT).show()
                        loadChannels()
                    }
                }
                .show()
            return
        }
        flipFavourite(channel, position)
    }

    private fun flipFavourite(channel: Channel, position: Int) {
        val added = favourites.toggle(channel)
        Toast.makeText(this, if (added) R.string.fav_added else R.string.fav_removed, Toast.LENGTH_SHORT).show()
        if (selectedCategory == 0) showChannels() else channelAdapter.notifyItemChanged(position)
    }

    /** The ＋ button: add a channel, add a playlist, or remove ones added before. */
    private fun showAddMenu() {
        val options = arrayOf(
            getString(R.string.add_channel),
            getString(R.string.add_playlist),
            getString(R.string.remove_added),
            getString(R.string.check_updates, updater.currentVersionName),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.add_menu_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showAddDialog(isPlaylist = false)
                    1 -> showAddDialog(isPlaylist = true)
                    2 -> showRemoveDialog()
                    else -> updater.check(manual = true)
                }
            }
            .show()
    }

    private fun showAddDialog(isPlaylist: Boolean) {
        val view = layoutInflater.inflate(R.layout.dialog_add, null)
        val name = view.findViewById<EditText>(R.id.addName)
        val url = view.findViewById<EditText>(R.id.addUrl)
        view.findViewById<TextView>(R.id.addHelp).setText(
            if (isPlaylist) R.string.add_playlist_help else R.string.add_channel_help
        )

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isPlaylist) R.string.add_playlist else R.string.add_channel)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            // Checked here so a bad link keeps the dialog open instead of losing what was typed.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val link = url.text.toString().trim()
                if (!link.startsWith("http://", true) && !link.startsWith("https://", true)) {
                    url.error = getString(R.string.add_bad_url)
                    url.requestFocus()
                    return@setOnClickListener
                }
                val label = name.text.toString().trim().ifEmpty {
                    if (isPlaylist) "My playlist" else link.substringAfterLast('/').substringBefore('?').ifEmpty { "My channel" }
                }
                customSources.add(CustomSources.Source(label, link, isPlaylist))
                Toast.makeText(this, R.string.added, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                // Show the new category straight away.
                pendingCategory = if (isPlaylist) label else ChannelRepository.MY_CHANNELS
                loadChannels()
            }
        }
        dialog.show()
    }

    private fun showRemoveDialog() {
        val items = customSources.all()
        if (items.isEmpty()) {
            Toast.makeText(this, R.string.nothing_added, Toast.LENGTH_LONG).show()
            return
        }
        val labels = items.map {
            if (it.isPlaylist) getString(R.string.playlist_label, it.name) else it.name
        }.toTypedArray()
        val checked = BooleanArray(items.size)
        AlertDialog.Builder(this)
            .setTitle(R.string.remove_added)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(R.string.remove) { _, _ ->
                val urls = items.filterIndexed { i, _ -> checked[i] }.map { it.url }.toSet()
                if (urls.isNotEmpty()) {
                    customSources.remove(urls)
                    Toast.makeText(this, R.string.removed, Toast.LENGTH_SHORT).show()
                    loadChannels()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /**
     * If the app crashed last time, show what happened, with a way to send the details
     * and to clear added channels in case one of them caused it. Returns true if shown.
     */
    private fun showLastCrash(): Boolean {
        val file = App.crashFile(this)
        if (!file.exists()) return false
        val report = runCatching { file.readText() }.getOrDefault("")
        file.delete()
        AlertDialog.Builder(this)
            .setTitle(R.string.crash_title)
            .setMessage(getString(R.string.crash_message) + "\n\n" + report.take(1500))
            .setCancelable(false)
            .setPositiveButton(R.string.crash_share) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                runCatching { startActivity(Intent.createChooser(send, getString(R.string.crash_share))) }
                startNormally()
            }
            .setNeutralButton(R.string.crash_reset) { _, _ ->
                customSources.remove(customSources.all().map { it.url }.toSet())
                filesDir.listFiles()?.filter { it.name.startsWith("added_") }?.forEach { it.delete() }
                Toast.makeText(this, R.string.crash_reset_done, Toast.LENGTH_LONG).show()
                startNormally()
            }
            .setNegativeButton(R.string.crash_continue) { _, _ -> startNormally() }
            .show()
        return true
    }

    private fun startNormally() {
        if (ChannelRepository.channels.isEmpty()) loadChannels() else showAll()
        updater.checkOnStart()
    }
}
