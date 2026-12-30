package com.yapevoz.negocios

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class PaymentAdapter(
    private val onClick: (YapeRecord) -> Unit
) : RecyclerView.Adapter<PaymentAdapter.VH>() {

    private var items: List<YapeRecord> = emptyList()

    fun submitList(newItems: List<YapeRecord>) {
        items = newItems
        notifyDataSetChanged()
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
        private val tvSender: TextView = itemView.findViewById(R.id.tvItemSender)
        private val tvDateTime: TextView = itemView.findViewById(R.id.tvItemDateTime)
        private val tvCode: TextView = itemView.findViewById(R.id.tvItemCode)
        private val tvBadge: TextView = itemView.findViewById(R.id.tvItemBadge)
        private val tvAmount: TextView = itemView.findViewById(R.id.tvItemAmount)

        fun bind(rec: YapeRecord) {
            val ctx = itemView.context
            tvSender.text = rec.senderName
            tvDateTime.text = Formatters.formatDateTime(rec.timestampMs)
            tvAmount.text = Formatters.formatMoney(rec.amountCents)

            if (!rec.securityCode.isNullOrBlank()) {
                tvCode.visibility = View.VISIBLE
                tvCode.text = "Cód. ${rec.securityCode}"
            } else {
                tvCode.visibility = View.GONE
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

            itemView.setOnClickListener { onClick(rec) }
        }
    }
}
