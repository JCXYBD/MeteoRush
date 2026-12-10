package com.example.meteorush.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.meteorush.R
import com.example.meteorush.engine.model.GameMode
import com.example.meteorush.engine.model.PlanetConfig
import com.google.android.material.button.MaterialButton
import kotlin.math.roundToInt

class SetupFragment : Fragment(R.layout.fragment_setup) {

    private val host: AppHost
        get() = requireActivity() as AppHost

    private var mode: GameMode = GameMode.STORY
    private var selectedPlanetId: String = "geolyte"
    private var difficulty: Int = 2
    private var cpuLevel: Int = 1

    private lateinit var tvPreviewName: TextView
    private lateinit var tvPreviewMeta: TextView
    private lateinit var tvPreviewQuirk: TextView
    private lateinit var barGravity: ProgressBar
    private lateinit var barVerticalThrust: ProgressBar
    private lateinit var barHorizontalThrust: ProgressBar
    private lateinit var tvDifficultyLabel: TextView
    private lateinit var tvCpuLabel: TextView
    private lateinit var tvHighScoreHint: TextView
    private lateinit var planetPickerContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val modeName = arguments?.getString(ARG_MODE) ?: GameMode.STORY.name
        mode = GameMode.valueOf(modeName)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val btnBack = view.findViewById<MaterialButton>(R.id.btnBack)
        val tvTitle = view.findViewById<TextView>(R.id.tvSetupTitle)
        val tvHint = view.findViewById<TextView>(R.id.tvPlanetSectionHint)
        tvPreviewName = view.findViewById(R.id.tvPreviewName)
        tvPreviewMeta = view.findViewById(R.id.tvPreviewMeta)
        tvPreviewQuirk = view.findViewById(R.id.tvPreviewQuirk)
        barGravity = view.findViewById(R.id.barGravity)
        barVerticalThrust = view.findViewById(R.id.barVerticalThrust)
        barHorizontalThrust = view.findViewById(R.id.barHorizontalThrust)
        tvDifficultyLabel = view.findViewById(R.id.tvDifficultyLabel)
        tvCpuLabel = view.findViewById(R.id.tvCpuLabel)
        tvHighScoreHint = view.findViewById(R.id.tvHighScoreHint)
        planetPickerContainer = view.findViewById(R.id.planetPickerContainer)

        val seekDifficulty = view.findViewById<SeekBar>(R.id.seekDifficulty)
        val seekCpuLevel = view.findViewById<SeekBar>(R.id.seekCpuLevel)
        val btnStart = view.findViewById<MaterialButton>(R.id.btnStartLaunch)

        if (mode == GameMode.STORY) {
            tvTitle.text = "故事模式 · 5 关配置"
            tvHint.text = "选择母星（故事路线将自动回避该星球）"
            cpuLevel = 2
            seekCpuLevel.progress = 1
        } else {
            tvTitle.text = "自定义无尽模式配置"
            tvHint.text = "选择作战星球（全程沿用该星球物理规则）"
            cpuLevel = 1
            seekCpuLevel.progress = 0
        }

        btnBack.setOnClickListener {
            host.audioManager.playClick()
            host.openMenu()
        }

        seekDifficulty.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                difficulty = progress + 1
                refreshDifficultyLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        seekCpuLevel.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                cpuLevel = progress + 1
                refreshDifficultyLabels()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        btnStart.setOnClickListener {
            host.audioManager.playClick()
            host.startGame(mode, selectedPlanetId, difficulty, cpuLevel)
        }

        buildPlanetChips()
        updatePreview(host.planetRepository.getById(selectedPlanetId))
        refreshDifficultyLabels()
    }

    private fun buildPlanetChips() {
        planetPickerContainer.removeAllViews()
        val unlocked = host.saveRepository.getUnlockedPlanetIds()
        val enabled = host.planetRepository.getEnabledPlanets()
        if (selectedPlanetId !in unlocked) {
            selectedPlanetId = "geolyte"
        }

        for (planet in enabled) {
            val isUnlocked = planet.id in unlocked
            val btn = MaterialButton(requireContext()).apply {
                text = if (isUnlocked) "${planet.nameZh}\n${planet.gridWidth}列" else "🔒 ${planet.nameZh}"
                textSize = 12f
                isAllCaps = false
                isEnabled = isUnlocked
                val selected = planet.id == selectedPlanetId
                setBackgroundColor(
                    when {
                        !isUnlocked -> Color.parseColor("#1B2436")
                        selected -> Color.parseColor("#00ACC1")
                        else -> Color.parseColor("#1E2E4D")
                    }
                )
                setTextColor(if (isUnlocked) Color.WHITE else Color.parseColor("#64748B"))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = 16
                layoutParams = lp
                setOnClickListener {
                    host.audioManager.playClick()
                    selectedPlanetId = planet.id
                    buildPlanetChips()
                    updatePreview(planet)
                    refreshDifficultyLabels()
                }
            }
            planetPickerContainer.addView(btn)
        }
    }

    private fun updatePreview(planet: PlanetConfig) {
        tvPreviewName.text = "${planet.nameEn} · ${planet.nameZh} (${planet.nameJp})"
        tvPreviewMeta.text = "列宽 ${planet.gridWidth} 列  |  物理模式：${planet.physicsMode.name}  |  燃渣还原 ${planet.baseRevertSec}s"
        tvPreviewQuirk.text = planet.quirkSummary
        barGravity.progress = ((planet.gravity / 22f) * 100f).roundToInt().coerceIn(5, 100)
        barVerticalThrust.progress = ((planet.verticalPower.coerceAtMost(12f) / 12f) * 100f).roundToInt().coerceIn(0, 100)
        barHorizontalThrust.progress = ((planet.horizontalPower.coerceAtMost(12f) / 12f) * 100f).roundToInt().coerceIn(0, 100)
    }

    private fun refreshDifficultyLabels() {
        val diffDesc = when (difficulty) {
            1 -> "轻松"
            2 -> "标准"
            3 -> "进阶"
            4 -> "高压"
            else -> "极限"
        }
        val cpuDesc = when (cpuLevel) {
            1 -> "无干扰纯享"
            2 -> "轻度空投"
            3 -> "中度干扰"
            4 -> "高压空投"
            else -> "灰块暴雨"
        }
        tvDifficultyLabel.text = "DIFFICULTY（环境掉落压力）：Lv $difficulty · $diffDesc"
        tvCpuLabel.text = "CPU LEVEL（垃圾灰块干扰）：Lv $cpuLevel · $cpuDesc"
        val best = host.saveRepository.getHighScore(mode, selectedPlanetId, difficulty)
        tvHighScoreHint.text = "当前星球 & 难度最高分：$best"
    }

    companion object {
        private const val ARG_MODE = "arg_mode"

        fun newInstance(mode: GameMode): SetupFragment = SetupFragment().apply {
            arguments = Bundle().apply { putString(ARG_MODE, mode.name) }
        }
    }
}
