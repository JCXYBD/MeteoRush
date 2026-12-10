package com.example.meteorush.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.fragment.app.Fragment
import com.example.meteorush.R
import com.example.meteorush.engine.model.GameMode
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MenuFragment : Fragment(R.layout.fragment_menu) {

    private val host: AppHost
        get() = requireActivity() as AppHost

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tvUnlockProgress = view.findViewById<TextView>(R.id.tvUnlockProgress)
        val btnStory = view.findViewById<MaterialButton>(R.id.btnStoryMode)
        val btnEndless = view.findViewById<MaterialButton>(R.id.btnEndlessMode)
        val btnCodex = view.findViewById<MaterialButton>(R.id.btnPlanetCodex)
        val switchSound = view.findViewById<SwitchCompat>(R.id.switchSound)
        val switchHaptic = view.findViewById<SwitchCompat>(R.id.switchHaptic)
        val btnAnalytics = view.findViewById<MaterialButton>(R.id.btnAnalytics)

        val enabledCount = host.planetRepository.getEnabledPlanets().size
        val unlockedCount = host.saveRepository.getUnlockedPlanetIds()
            .count { id -> host.planetRepository.getEnabledPlanets().any { it.id == id } }
        tvUnlockProgress.text = "已解锁星球：$unlockedCount / $enabledCount"

        switchSound.isChecked = host.saveRepository.isSoundEnabled()
        switchHaptic.isChecked = host.saveRepository.isHapticEnabled()

        switchSound.setOnCheckedChangeListener { _, isChecked ->
            host.saveRepository.setSoundEnabled(isChecked)
            if (isChecked) host.audioManager.playClick()
        }

        switchHaptic.setOnCheckedChangeListener { _, isChecked ->
            host.saveRepository.setHapticEnabled(isChecked)
        }

        btnStory.setOnClickListener {
            host.audioManager.playClick()
            host.openSetup(GameMode.STORY)
        }

        btnEndless.setOnClickListener {
            host.audioManager.playClick()
            host.openSetup(GameMode.ENDLESS)
        }

        btnCodex.setOnClickListener {
            host.audioManager.playClick()
            host.openCodex()
        }

        btnAnalytics.setOnClickListener {
            host.audioManager.playClick()
            showAnalyticsDialog()
        }
    }

    private fun showAnalyticsDialog() {
        val summary = host.analyticsLogger.summarize()
        val report = summary.formatReport(host.analyticsLogger.logFilePath)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("用户体验量化埋点统计")
            .setMessage(report)
            .setPositiveButton("复制 JSONL 日志") { _, _ ->
                val jsonl = host.analyticsLogger.exportJsonl()
                val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("MeteoRush Analytics", jsonl.ifBlank { report }))
                Toast.makeText(requireContext(), "已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("清空日志") { _, _ ->
                host.analyticsLogger.clearAll()
                Toast.makeText(requireContext(), "埋点日志已清空", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("关闭", null)
            .show()
    }
}
