package com.familycare.ui.schedule

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.familycare.R
import com.familycare.data.model.FamilyJournal
import com.familycare.util.MedicationUiHelper
import com.google.android.material.imageview.ShapeableImageView
import java.util.Date

class FamilyJournalAdapter(
    private val currentUid: String,
    private val isAdmin: Boolean,
    private val onDeleteClick: (FamilyJournal) -> Unit
) : RecyclerView.Adapter<FamilyJournalAdapter.JournalViewHolder>() {

    private var items: List<FamilyJournal> = emptyList()

    fun submitList(newItems: List<FamilyJournal>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): JournalViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_family_journal, parent, false)
        return JournalViewHolder(view)
    }

    override fun onBindViewHolder(holder: JournalViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class JournalViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivAuthorAvatar: ShapeableImageView = itemView.findViewById(R.id.ivJournalAuthorAvatar)
        private val tvAuthorName: TextView = itemView.findViewById(R.id.tvJournalAuthorName)
        private val tvTime: TextView = itemView.findViewById(R.id.tvJournalTime)
        private val tvTargetBadge: TextView = itemView.findViewById(R.id.tvJournalTargetBadge)
        private val btnDelete: ImageView = itemView.findViewById(R.id.btnDeleteJournal)
        private val tvContent: TextView = itemView.findViewById(R.id.tvJournalContent)

        fun bind(item: FamilyJournal) {
            val authorDisplayName = item.authorName.ifBlank { "Thành viên" }
            tvAuthorName.text = authorDisplayName

            ivAuthorAvatar.setImageResource(
                MedicationUiHelper.resolveAvatarDrawable(
                    avatarKey = item.authorAvatarKey,
                    fallbackRelation = authorDisplayName
                )
            )

            val formattedTime = if (item.createdAtMillis > 0L) {
                MedicationUiHelper.formatTime(Date(item.createdAtMillis))
            } else {
                ""
            }
            tvTime.text = formattedTime
            tvTime.visibility = if (formattedTime.isNotEmpty()) View.VISIBLE else View.GONE

            tvTargetBadge.text = item.targetMemberName.ifBlank { FamilyJournal.TARGET_ALL_NAME }
            tvContent.text = item.content

            val canDelete = isAdmin || item.authorUid == currentUid
            btnDelete.visibility = if (canDelete) View.VISIBLE else View.GONE
            btnDelete.setOnClickListener {
                onDeleteClick(item)
            }
        }
    }
}
