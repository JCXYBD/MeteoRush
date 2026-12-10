package com.example.meteorush.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.meteorush.R
import com.example.meteorush.engine.model.GameMode
import com.google.android.material.button.MaterialButton

class PlanetCodexFragment : Fragment(R.layout.fragment_codex) {

    private val host: AppHost
        get() = requireActivity() as AppHost

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val btnBack = view.findViewById<MaterialButton>(R.id.btnBack)
        val tvTitle = view.findViewById<TextView>(R.id.tvCodexTitle)
        val container = view.findViewById<LinearLayout>(R.id.codexListContainer)

        btnBack.setOnClickListener {
            host.audioManager.playClick()
            host.openMenu()
        }

        val enabled = host.planetRepository.getEnabledPlanets()
        val unlocked = host.saveRepository.getUnlockedPlanetIds()
        val unlockedCount = enabled.count { it.id in unlocked }
        tvTitle.text = "星球图鉴 ($unlockedCount / ${enabled.size} 已解锁)"

        container.removeAllViews()
        for (planet in enabled) {
            val isUnlocked = planet.id in unlocked
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor(if (isUnlocked) "#17233E" else "#111827"))
                setPadding(28, 22, 28, 22)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 20
                layoutParams = lp
            }

            val roleTag = when {
                planet.isStarter -> "初始星球"
                planet.isBoss -> "Boss 星球"
                else -> "特色解锁"
            }
            val statusTag = if (isUnlocked) "已解锁" else "🔒 未解锁（通过故事模式解锁）"

            val titleView = TextView(requireContext()).apply {
                text = "${planet.nameEn} · ${planet.nameZh} (${planet.nameJp})"
                setTextColor(if (isUnlocked) Color.parseColor(planet.themeAccentHex) else Color.parseColor("#64748B"))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val metaView = TextView(requireContext()).apply {
                val bestEndless = (1..5).maxOf { d -> host.saveRepository.getHighScore(GameMode.ENDLESS, planet.id, d) }
                text = "[$roleTag]  $statusTag  |  ${planet.gridWidth}列 · ${planet.physicsMode.name}  |  无尽最高分: $bestEndless"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 12f
                setPadding(0, 6, 0, 6)
            }

            val descView = TextView(requireContext()).apply {
                text = planet.quirkSummary
                setTextColor(if (isUnlocked) Color.parseColor("#E2E8F0") else Color.parseColor("#64748B"))
                textSize = 13f
            }

            card.addView(titleView)
            card.addView(metaView)
            card.addView(descView)
            container.addView(card)
        }
    }
}
