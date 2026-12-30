package com.yapevoz.negocios

import android.graphics.Paint
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView

class PaymentAdapter(
    private val onClick: (YapeRecord) -> Unit,
    private val onToggleDelivered: (YapeRecord) -> Unit
) : RecyclerView.Adapter<PaymentAdapter.VH>() {

    private var items: List<YapeRecord> = emptyList()
    private var highlightedId: Long = -1L

    fun submitList(newItems: List<YapeRecord>, highlightId: Long = -1L) {
        items = newItems
        highlightedId = highlightId
        notifyDataSetChanged()
    }

    fun clearHighlight() {
        if (highlightedId != -1L) {
            highlightedId = -1L
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_payment, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val card: MaterialCardView = itemView.findViewById(R.id.cardPaymentItem)
        private val tvSender: TextView = itemView.findViewById(R.id.tvItemSender)
        private val tvDateTime: TextView = itemView.findViewById(R.id.tvItemDateTime)
        private val tvNote: TextView = itemView.findViewById(R.id.tvItemNote)
        private val tvWallet: TextView = itemView.findViewById(R.id.tvItemWallet)
        private val tvCode: TextView = itemView.findViewById(R.id.tvItemCode)
        private val tvBadge: TextView = itemView.findViewById(R.id.tvItemBadge)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvItemAmount)
        private val tvBtnDelivered: TextView = itemView.findViewById(R.id.tvBtnDelivered)

        fun bind(rec: YapeRecord) {
            val ctx = itemView.context
            tvSender.text = rec.senderName
            tvDateTime.text = Formatters.formatDateTime(rec.timestampMs)
            tvAmount.text = Formatters.formatMoney(rec.amountCents)

            if (rec.id == highlightedId) {
                card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.row_highlight))
                card.strokeColor = ContextCompat.getColor(ctx, R.color.checalo_cyan)
            } else {
                card.setCardBackgroundColor(ContextCompat.getColor(ctx, R.color.surface_card))
                card.strokeColor = ContextCompat.getColor(ctx, R.color.divider_soft)
            }

            if (rec.source == "PLIN") {
                tvWallet.text = "PLIN"
                tvWallet.setBackgroundResource(R.drawable.bg_pill_plin)
                tvWallet.setTextColor(ContextCompat.getColor(ctx, R.color.plin_teal_dark))
            } else {
                tvWallet.text = "YAPE"
                tvWallet.setBackgroundResource(R.drawable.bg_pill_cyan)
                tvWallet.setTextColor(ContextCompat.getColor(ctx, R.color.checalo_cyan_dark))
            }

            if (!rec.securityCode.isNullOrBlank()) {
                tvCode.visibility = View.VISIBLE
                tvCode.text = "Cód. ${rec.securityCode}"
            } else {
                tvCode.visibility = View.GONE
            }

            if (rec.note.isNotBlank()) {
                tvNote.visibility = View.VISIBLE
                tvNote.text = "Nota: ${rec.note}"
            } else {
                tvNote.visibility = View.GONE
            }

            if (rec.voided) {
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = "ANULADO"
                tvBadge.setBackgroundResource(R.drawable.bg_pill_red)
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.status_danger))
                tvAmount.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
                tvAmount.paintFlags = tvAmount.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            } else if (rec.isTest) {
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = "PRUEBA"
                tvBadge.setBackgroundResource(R.drawable.bg_pill_amber)
                tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.checalo_amber_dark))
                tvAmount.setTextColor(ContextCompat.getColor(ctx, R.color.status_success))
                tvAmount.paintFlags = tvAmount.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            } else {
                tvBadge.visibility = View.GONE
                tvAmount.setTextColor(ContextCompat.getColor(ctx, R.color.status_success))
                tvAmount.paintFlags = tvAmount.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            }

            if (rec.delivered) {
                tvBtnDelivered.text = "✓ Entregado"
                tvBtnDelivered.setBackgroundResource(R.drawable.bg_pill_success)
                tvBtnDelivered.setTextColor(ContextCompat.getColor(ctx, R.color.status_success))
            } else {
                tvBtnDelivered.text = "Entregar"
                tvBtnDelivered.setBackgroundResource(R.drawable.bg_chip_unselected)
                tvBtnDelivered.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary))
            }

            tvBtnDelivered.setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onToggleDelivered(rec)
            }
            itemView.setOnClickListener { onClick(rec) }
        }
    }
}
