package com.example.tensorweb // ПРОВЕРЬ, ЧТОБЫ ЭТО СОВПАДАЛО С ТВОИМ PACKAGE

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class SuggestionsAdapter(
    private val items: List<String>,
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<SuggestionsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(android.R.id.text1)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_1, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.text.apply {
            text = items[position]
            textSize = 14f // Чуть более компактный шрифт
            setTextColor(android.graphics.Color.BLACK)

            // ВАЖНО: Делаем фон текста прозрачным, чтобы просвечивала карточка
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            // Более плотные отступы
            setPadding(40, 20, 40, 20)

            setOnClickListener { onClick(items[position]) }
        }
    }

    override fun getItemCount() = items.size
}