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
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var favourites: Favourites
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        favourites = Favourites(this)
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

        if (ChannelRepository.channels.isEmpty()) loadChannels() else showAll()
    }

    override fun onResume() {
        super.onResume()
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
            statusMessage = if (result.fromCache) getString(R.string.offline_copy) else ""
            showAll()
            categoryList.post { categoryList.getChildAt(selectedCategory.coerceAtMost(categoryList.childCount - 1))?.requestFocus() }
        }
    }

    private fun showAll() {
        progress.visibility = View.GONE
        groups = listOf(getString(R.string.favourites), getString(R.string.all)) +
            ChannelRepository.channels.map { it.group }.distinct()
        if (selectedCategory >= groups.size) selectedCategory = 1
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
        val added = favourites.toggle(channel)
        Toast.makeText(this, if (added) R.string.fav_added else R.string.fav_removed, Toast.LENGTH_SHORT).show()
        if (selectedCategory == 0) showChannels() else channelAdapter.notifyItemChanged(position)
    }
}
