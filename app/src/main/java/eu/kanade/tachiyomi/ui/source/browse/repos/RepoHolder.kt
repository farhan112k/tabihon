package eu.kanade.tachiyomi.ui.source.browse.repos

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import coil.load
import eu.davidea.viewholders.FlexibleViewHolder
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.databinding.RepoItemBinding
import eu.kanade.tachiyomi.extension.model.RepoMetadata
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.getResourceColor

class RepoHolder(
    view: View,
    val adapter: RepoAdapter,
) : FlexibleViewHolder(view, adapter) {
    private val binding = RepoItemBinding.bind(view)

    // State of the item currently bound to this holder
    private var createRepo = false
    private var hasDiscord = false
    private var isLoading = false

    // Button that confirms the edit: "+" / check for the Add item, pencil / check for normal items
    private val actionButton
        get() = if (createRepo) binding.addButton else binding.editButton

    init {
        binding.editButton.setOnClickListener { submitChanges() }
        binding.addButton.setOnClickListener { submitChanges() }
        binding.cancelButton.setOnClickListener { cancelEditing() }
        binding.discordButton.setOnClickListener {
            adapter.repoItemListener.onDiscordClick(flexibleAdapterPosition)
        }
        binding.copyUrlButton.setOnClickListener {
            adapter.repoItemListener.onCopyUrlClick(flexibleAdapterPosition)
        }
        // Delete the store this row represents. Uses the same listener the old
        // "open store turns into delete while editing" button used, so the controller
        // logic (removing from prefs, refreshing the list) stays unchanged
        binding.deleteButton.setOnClickListener {
            adapter.repoItemListener.onItemDelete(flexibleAdapterPosition)
            hideKeyboard()
        }
        binding.editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitChanges()
            }
            true
        }
    }

    fun bind(
        repo: String,
        metadata: RepoMetadata?,
    ) {
        createRepo = repo == RepoPresenter.CREATE_REPO_ITEM
        hasDiscord = metadata?.discordUrl != null
        val isEditingNow = itemView.isActivated

        if (createRepo) {
            // "Add store" item: only the title and the + button are shown
            binding.title.text = itemView.context.getString(R.string.action_add_repo)
            binding.title.setTextColor(
                ContextCompat.getColor(itemView.context, R.color.material_on_background_disabled),
            )
            binding.editText.setText(adapter.pendingUrl.orEmpty())
            adapter.pendingUrl = null
            binding.editText.hint = ""
            binding.actionRow.isVisible = false
            binding.addButton.isVisible = true
            binding.addButton.icon = ContextCompat.getDrawable(itemView.context, R.drawable.ic_add_24dp)
            setTitleBias(0.5f)
            setAvatarVisible(false)
            binding.cancelButton.isVisible = false
        } else {
            binding.title.text = metadata?.name?.takeIf { it.isNotBlank() } ?: repo
            binding.title.maxLines = 2
            binding.title.setTextColor(itemView.context.getResourceColor(R.attr.colorOnBackground))
            binding.openStoreButton.setOnClickListener {
                adapter.repoItemListener.onLogoClick(flexibleAdapterPosition)
            }
            binding.editText.setText(repo)
            binding.copyUrlButton.isVisible = !isEditingNow
            binding.actionRow.isVisible = true
            binding.addButton.isVisible = false
            setAvatarVisible(true)
            binding.cancelButton.isVisible = false
            setTitleBias(0f) // keep the title top aligned

            // Avatar comes from the GitHub owner found in the repo URL or website
            val avatarUrl = githubAvatarUrlFrom(repo) ?: githubAvatarUrlFrom(metadata?.website)
            if (avatarUrl != null) {
                binding.repoAvatar.load(avatarUrl) {
                    placeholder(R.drawable.ic_extension_24dp)
                    error(R.drawable.ic_extension_24dp)
                }
            } else {
                binding.repoAvatar.setImageResource(R.drawable.ic_extension_24dp)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun isEditing(editing: Boolean) {
        itemView.isActivated = editing
        binding.title.isInvisible = editing
        binding.editText.isInvisible = !editing
        // Discord and copy are hidden while the URL is being edited
        binding.discordButton.isVisible = !editing && !createRepo && hasDiscord
        binding.copyUrlButton.isVisible = !editing && !createRepo
        // Cancel is only needed on the "Add store" row, and only while its field is open
        binding.cancelButton.isVisible = editing && createRepo
        binding.cancelButton.isActivated = false
        binding.cancelButton.jumpDrawablesToCurrentState()

        if (editing) {
            binding.editText.inputType = InputType.TYPE_TEXT_VARIATION_URI
            binding.editText.requestFocus()
            binding.editText.selectAll()
            actionButton.icon = ContextCompat.getDrawable(itemView.context, R.drawable.ic_check_24dp)
            actionButton.iconTint =
                ColorStateList.valueOf(itemView.context.getResourceColor(R.attr.colorPrimary))
            showKeyboard()
        } else {
            binding.editText.clearFocus()
            actionButton.icon =
                ContextCompat.getDrawable(
                    itemView.context,
                    if (createRepo) R.drawable.ic_add_24dp else R.drawable.ic_edit_24dp,
                )
            actionButton.iconTint =
                ColorStateList.valueOf(itemView.context.getResourceColor(R.attr.colorOnBackground))
        }
    }

    /**
     * Shows a spinner in place of the edit/checkmark button while this repo is being
     * validated over the network, e.g. right after the user confirms an add or rename.
     */
    fun setLoading(loading: Boolean) {
        isLoading = loading
        val progress = if (createRepo) binding.addProgress else binding.editProgress
        progress.isVisible = loading
        actionButton.isInvisible = loading
        binding.editText.isEnabled = !loading
    }
    private fun setTitleBias(bias: Float) {
        listOf(binding.title, binding.editText).forEach { view ->
            val lp = view.layoutParams as ConstraintLayout.LayoutParams
            lp.verticalBias = bias
            view.layoutParams = lp
        }
    }

    private fun submitChanges() {
        if (binding.editText.isVisible) {
            if (isLoading) return
            adapter.repoItemListener.onRepoRename(flexibleAdapterPosition, binding.editText.text.toString())
        } else {
            itemView.performClick()
        }
        hideKeyboard()
    }

    private fun showKeyboard() {
        val inputMethodManager = itemView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        inputMethodManager.showSoftInput(binding.editText, WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
    }

    private fun hideKeyboard() {
        val inputMethodManager = itemView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        inputMethodManager.hideSoftInputFromWindow(binding.editText.windowToken, 0)
    }

    private fun setAvatarVisible(visible: Boolean) {
        binding.repoAvatar.isInvisible = !visible
        binding.repoAvatar.updateLayoutParams<ConstraintLayout.LayoutParams> {
            width = if (visible) 48.dpToPx else 0
        }
        binding.title.updateLayoutParams<ConstraintLayout.LayoutParams> {
            marginStart = if (visible) 12.dpToPx else 4.dpToPx
        }
    }

    // Closes the Add field without saving: clears what was typed and returns to the idle row
    private fun cancelEditing() {
        binding.editText.setText("")
        hideKeyboard()
        isEditing(false)
    }
}

// Matches github.com/<owner>/ and raw.githubusercontent.com/<owner>/ URLs
private val githubOwnerRegex =
    Regex("""(?:https?://)?(?:raw\.githubusercontent\.com|github\.com)/([^/]+)/""", RegexOption.IGNORE_CASE)

// Matches <owner>.github.io sites
private val githubPagesRegex =
    Regex("""(?:https?://)?([^./]+)\.github\.io""", RegexOption.IGNORE_CASE)

// Builds the GitHub avatar URL for the owner found in the given URL, or null if none
private fun githubAvatarUrlFrom(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val owner =
        githubOwnerRegex.find(url)?.groupValues?.get(1)
            ?: githubPagesRegex.find(url)?.groupValues?.get(1)
            ?: return null
    return "https://github.com/$owner.png"
}
