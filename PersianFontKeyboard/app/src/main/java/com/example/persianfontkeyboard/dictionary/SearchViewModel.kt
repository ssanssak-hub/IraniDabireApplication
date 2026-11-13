package com.example.persianfontkeyboard.dictionary

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

class SearchViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = DictionaryRepository.get(app)

    val items = MutableLiveData<List<WordEntity>>(emptyList())
    val loading = MutableLiveData(false)
    val message = MutableLiveData<String?>(null)

    var query = ""
    var language = ""
    var pos = ""
    var dictId = ""
    var script = ""
    var sort = 0
    var favOnly = false

    /** فقط واژه‌های دارای صدا (ضبط دستی یا لینک صوتی). */
    var voiceOnly = false

    private var endReached = false
    private var job: Job? = null
    private val pageSize = 40

    fun reload(autoOnline: Boolean = true) {
        job?.cancel()
        endReached = false
        job = viewModelScope.launch {
            loading.value = true
            try {
                repo.ensureSeeded()
                val r = repo.search(query, language, pos, dictId, pageSize, 0, sort, script, favOnly, voiceOnly)
                items.value = r
                endReached = r.size < pageSize
                if (r.isEmpty() && autoOnline && query.isNotBlank() && dictId.isEmpty()) {
                    onlineInternal(silent = true)
                }
            } finally {
                loading.value = false
            }
        }
    }

    fun loadMore() {
        if (endReached || loading.value == true) return
        job?.cancel()
        job = viewModelScope.launch {
            loading.value = true
            try {
                val current = items.value ?: emptyList()
                val r = repo.search(query, language, pos, dictId, pageSize, current.size, sort, script, favOnly, voiceOnly)
                endReached = r.size < pageSize
                items.value = current + r
            } finally {
                loading.value = false
            }
        }
    }

    fun searchOnline() {
        if (query.isBlank()) {
            message.value = AppLang.t("برای جستجوی آنلاین، ابتدا چیزی تایپ کنید.", "For online search, first type something.")
            return
        }
        job?.cancel()
        job = viewModelScope.launch {
            loading.value = true
            try {
                onlineInternal(silent = false)
            } finally {
                loading.value = false
            }
        }
    }

    private suspend fun onlineInternal(silent: Boolean) {
        val res = runSafely { DictionaryRemote.searchApproved(query) }
        res.onSuccess { remote ->
            if (remote.isEmpty()) {
                if (!silent) message.value = AppLang.t("در فضای آنلاین هم نتیجه‌ای پیدا نشد.", "No result was found in the online space either.")
            } else {
                repo.cacheRemote(remote)
                items.value = repo.search(query, language, pos, dictId, pageSize, 0, sort, script, favOnly, voiceOnly)
                endReached = true
            }
        }.onFailure {
            if (!silent) message.value = friendlyError(it)
        }
    }

    fun consumeMessage() {
        message.value = null
    }
}
