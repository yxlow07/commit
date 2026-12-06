package dev.yxuan.commit.quickadd

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import dev.yxuan.commit.appContainer
import dev.yxuan.commit.data.db.entity.CommitmentType
import dev.yxuan.commit.domain.theme.ActiveTheme
import dev.yxuan.commit.ui.collection.CollectionItemDialog
import dev.yxuan.commit.ui.lists.ListItemDialog
import dev.yxuan.commit.ui.lists.place
import dev.yxuan.commit.ui.theme.CommitTheme
import dev.yxuan.commit.widget.CommitmentIdParam
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The widget's + on a list or collection tab: the app's own "New item" dialog, shown over the home
 * screen, so a list entry takes a place and description and a collection item a photo, group and
 * tick, exactly as in the app. Saving or cancelling closes it.
 */
class QuickEntryActivity : ComponentActivity() {

    private val commitmentId = MutableStateFlow<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        commitmentId.value = intent.getStringExtra(CommitmentIdParam.name)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        commitmentId.value = intent.getStringExtra(CommitmentIdParam.name)
        val container = appContainer
        val themeFlow = container.themeRepository.observeActive()
        val commitmentFlow = commitmentId.flatMapLatest { id ->
            if (id == null) flowOf(null) else container.commitmentRepository.observeActive().map { list -> list.firstOrNull { it.id == id } }
        }
        val groupsFlow = commitmentId.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else container.collectionRepository.observeGroups(id)
        }
        val listItemsFlow = commitmentId.flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else container.listRepository.observeItems(id)
        }

        setContent {
            val activeTheme by themeFlow.collectAsState(ActiveTheme.Default)
            CommitTheme(active = activeTheme) {
                val commitment by commitmentFlow.collectAsState(null)
                val loadedGroups by groupsFlow.collectAsState(null)
                val listItems by listItemsFlow.collectAsState(emptyList())
                val target = commitment ?: return@CommitTheme
                when (target.type) {
                    CommitmentType.LIST -> ListItemDialog(
                        item = null,
                        nearby = listItems.filter { it.locationLat != null }.maxByOrNull { it.updatedAt }?.place,
                        onDismiss = ::finish,
                        onSave = { title, description, place ->
                            lifecycleScope.launch {
                                container.listRepository.save(null, target.id, title, description, place)
                                finish()
                            }
                        },
                        onDelete = null,
                    )
                    CommitmentType.COLLECTION -> {
                        // A collection's items live in groups; with none there is nowhere to put one.
                        val groups = loadedGroups ?: return@CommitTheme
                        val first = groups.firstOrNull()
                        if (first == null) {
                            Toast.makeText(this@QuickEntryActivity, "Add a group in ${target.name} first", Toast.LENGTH_LONG).show()
                            finish()
                            return@CommitTheme
                        }
                        CollectionItemDialog(
                            initial = null,
                            groups = groups,
                            groupId = first.id,
                            photo = null,
                            cameraFile = { container.collectionPhotos.cameraFile() },
                            onDismiss = ::finish,
                            onDelete = null,
                            onSave = { input ->
                                lifecycleScope.launch {
                                    container.collectionRepository.saveItem(null, input)
                                    finish()
                                }
                            },
                        )
                    }
                    else -> finish()
                }
            }
        }
    }
}
