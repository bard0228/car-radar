package tw.bard.carradar.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tw.bard.carradar.data.AudioFocusMode
import tw.bard.carradar.data.CameraRepository
import tw.bard.carradar.data.OverlayDisplayMode
import tw.bard.carradar.data.Prefs
import tw.bard.carradar.databinding.ActivitySettingsBinding
import tw.bard.carradar.service.RadarMonitorService
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class SettingsActivity : BaseLiquidActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: Prefs
    private lateinit var repo: CameraRepository

    private val btPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) openBluetoothPicker()
        else Toast.makeText(this, "需要鄰近裝置權限才能讀取已配對藍牙", Toast.LENGTH_SHORT).show()
    }

    private val bgLocLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Toast.makeText(this, if (granted) "已取得背景位置權限" else "請在系統設定選擇一律允許", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySafeInsets(binding.rootContainer)

        prefs = Prefs(this)
        repo = CameraRepository(this)

        binding.btnBack.setOnClickListener { finish() }

        // Bluetooth
        binding.switchBtAuto.isChecked = prefs.btAutoEnabled
        binding.switchBtAuto.setOnCheckedChangeListener { _, checked ->
            prefs.btAutoEnabled = checked
        }
        binding.btnPickBt.setOnClickListener { pickBluetoothDevices() }
        updateBtSummary()

        // Distance Sliders
        binding.sliderLow.value = prefs.lowSpeedDistM.toFloat().coerceIn(100f, 1200f)
        binding.sliderMid.value = prefs.midSpeedDistM.toFloat().coerceIn(100f, 1200f)
        binding.sliderHigh.value = prefs.highSpeedDistM.toFloat().coerceIn(100f, 1200f)
        binding.sliderTech.value = prefs.techDistM.toFloat().coerceIn(100f, 800f)
        updateDistLabels()

        binding.sliderLow.addOnChangeListener { _, v, _ ->
            prefs.lowSpeedDistM = v.toInt()
            updateDistLabels()
        }
        binding.sliderMid.addOnChangeListener { _, v, _ ->
            prefs.midSpeedDistM = v.toInt()
            updateDistLabels()
        }
        binding.sliderHigh.addOnChangeListener { _, v, _ ->
            prefs.highSpeedDistM = v.toInt()
            updateDistLabels()
        }
        binding.sliderTech.addOnChangeListener { _, v, _ ->
            prefs.techDistM = v.toInt()
            updateDistLabels()
        }

        // Audio focus & volume
        if (prefs.audioFocusMode == AudioFocusMode.DUCK) binding.rbDuck.isChecked = true
        else binding.rbMix.isChecked = true
        binding.rgAudioFocus.setOnCheckedChangeListener { _, checkedId ->
            prefs.audioFocusMode = if (checkedId == binding.rbMix.id) AudioFocusMode.MIX else AudioFocusMode.DUCK
        }
        binding.sliderVolume.value = prefs.voiceVolumePct.toFloat().coerceIn(10f, 100f)
        binding.tvVolume.text = "語音播報音量：${prefs.voiceVolumePct}%"
        binding.sliderVolume.addOnChangeListener { _, v, _ ->
            prefs.voiceVolumePct = v.toInt()
            binding.tvVolume.text = "語音播報音量：${prefs.voiceVolumePct}%"
        }
        val testPlayer = tw.bard.carradar.audio.RadarAudioPlayer(
            this,
            prefs,
            tw.bard.carradar.data.VoicePackManager(this)
        )
        binding.btnTestVolume.setOnClickListener {
            testPlayer.playPhrases(listOf("80"))
        }

        // Overlay
        binding.switchOverlay.isChecked = prefs.overlayEnabled
        binding.switchOverlay.setOnCheckedChangeListener { _, checked ->
            prefs.overlayEnabled = checked
        }
        if (prefs.overlayMode == OverlayDisplayMode.ALWAYS) binding.rbAlways.isChecked = true
        else binding.rbApproachOnly.isChecked = true
        binding.rgOverlayMode.setOnCheckedChangeListener { _, checkedId ->
            prefs.overlayMode = if (checkedId == binding.rbAlways.id) OverlayDisplayMode.ALWAYS else OverlayDisplayMode.APPROACH_ONLY
        }
        binding.btnOverlayPerm.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "懸浮視窗權限已開啟", Toast.LENGTH_SHORT).show()
            }
        }
        setupOrbAppearanceControls()

        // Background location & battery optimization
        updatePermissionLabels()
        binding.btnBgLocation.setOnClickListener {
            if (!RadarMonitorService.hasLocationPermission(this)) {
                Toast.makeText(this, "請先在權限頁開啟位置並設為「一律允許」", Toast.LENGTH_SHORT).show()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bgLocLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            }
        }
        binding.btnBatteryOpt.setOnClickListener {
            val pm = getSystemService(PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                @SuppressLint("BatteryLife")
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                startActivity(i)
            } else {
                Toast.makeText(this, "已關閉電池最佳化", Toast.LENGTH_SHORT).show()
            }
        }

        // Online data sync
        updateSyncLabel()
        binding.btnUpdateData.setOnClickListener {
            binding.btnUpdateData.isEnabled = false
            binding.btnUpdateData.text = "更新中..."
            lifecycleScope.launch {
                val res = repo.refreshFromOpenData(prefs)
                binding.btnUpdateData.isEnabled = true
                binding.btnUpdateData.text = "線上更新政府測速點資料"
                res.onSuccess { summary ->
                    RadarMonitorService.reloadData(this@SettingsActivity)
                    updateSyncLabel()
                    Toast.makeText(
                        this@SettingsActivity,
                        "已更新：固定測速 ${summary.fixedCount} 筆 ＋ 科技執法 ${summary.techCount} 筆（自訂 ${summary.customCount} 筆已保留）",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(this@SettingsActivity, "更新失敗：${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnCrashLogs.setOnClickListener {
            startActivity(Intent(this, CrashLogActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionLabels()
    }

    private fun updatePermissionLabels() {
        val hasBg = RadarMonitorService.hasBackgroundLocationPermission(this)
        binding.btnBgLocation.text = if (hasBg) "背景位置：已一律允許" else "背景位置：尚未一律允許 (點此開啟)"
        val pm = getSystemService(PowerManager::class.java)
        val noOpt = pm.isIgnoringBatteryOptimizations(packageName)
        binding.btnBatteryOpt.text = if (noOpt) "電池最佳化：已關閉" else "關閉電池最佳化 (防背景中斷)"
    }

    private fun updateDistLabels() {
        binding.tvLowDist.text = "低速 (<60 km/h)：${prefs.lowSpeedDistM} m"
        binding.tvMidDist.text = "中速 (60~89 km/h)：${prefs.midSpeedDistM} m"
        binding.tvHighDist.text = "高速 (>=90 km/h)：${prefs.highSpeedDistM} m"
        binding.tvTechDist.text = "路口科技執法 / 闖紅燈：${prefs.techDistM} m"
    }

    private fun updateBtSummary() {
        val count = prefs.btDeviceAddresses.size
        binding.tvBtDevices.text = if (count == 0) {
            "尚未選擇車機藍牙"
        } else {
            "已綁定 $count 台車機藍牙 (${prefs.btDeviceAddresses.joinToString(", ")})"
        }
    }

    private fun updateSyncLabel() {
        val ms = prefs.lastDataSyncMs
        if (ms <= 0L) {
            binding.tvSyncStatus.text = "使用內建最新警政署與各縣市開放資料"
        } else {
            val zdt = Instant.ofEpochMilli(ms).atZone(ZoneId.of("Asia/Taipei"))
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            binding.tvSyncStatus.text = "最後線上更新：${zdt.format(fmt)}"
        }
    }

    private fun pickBluetoothDevices() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        openBluetoothPicker()
    }

    @SuppressLint("MissingPermission")
    private fun openBluetoothPicker() {
        val bm = getSystemService(BluetoothManager::class.java)
        val adapter = bm?.adapter
        if (adapter == null) {
            Toast.makeText(this, "此裝置不支援藍牙", Toast.LENGTH_SHORT).show()
            return
        }
        val bonded = adapter.bondedDevices?.toList().orEmpty()
        if (bonded.isEmpty()) {
            Toast.makeText(this, "請先在系統設定配對車機藍牙", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = prefs.btDeviceAddresses.toMutableSet()
        val labels = bonded.map { "${it.name ?: "未知裝置"} (${it.address})" }.toTypedArray()
        val checked = BooleanArray(bonded.size) { idx -> selected.contains(bonded[idx].address) }

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this, tw.bard.carradar.R.style.Theme_CarRadar_Dialog)
            .setTitle("選擇車機藍牙裝置")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val addr = bonded[which].address
                if (isChecked) selected.add(addr) else selected.remove(addr)
            }
            .setPositiveButton("儲存") { _, _ ->
                prefs.btDeviceAddresses = selected
                updateBtSummary()
            }
            .setNegativeButton("取消", null)
            .create()
        dialog.window?.setBackgroundDrawableResource(tw.bard.carradar.R.drawable.bg_glass_dialog)
        dialog.show()
    }

    private fun setupOrbAppearanceControls() {
        val presetColors = listOf(
            0xFFDCECE3.toInt(), // 鼠尾草綠
            0xFFF4F7F5.toInt(), // 冰霜白
            0xFFDCE8F4.toInt(), // 晴空藍
            0xFFEFE6D8.toInt(), // 暖沙杏
            0xFFE7E2F0.toInt(), // 霧薰衣草
            0xFFCFD7D3.toInt()  // 曜石灰
        )

        val density = resources.displayMetrics.density
        val swatchSize = (34f * density).toInt()
        val swatchMargin = (8f * density).toInt()

        fun rebuildSwatches() {
            binding.orbSwatches.removeAllViews()
            val selectedColor = prefs.orbBaseColor
            for (c in presetColors) {
                val isSelected = (c == selectedColor)
                val dot = android.view.View(this).apply {
                    layoutParams = android.widget.LinearLayout.LayoutParams(swatchSize, swatchSize).apply {
                        marginEnd = swatchMargin
                    }
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(c)
                        setStroke(
                            if (isSelected) (2.5f * density).toInt() else (1f * density).toInt(),
                            if (isSelected) ContextCompat.getColor(this@SettingsActivity, tw.bard.carradar.R.color.accent_sage)
                            else android.graphics.Color.parseColor("#400F172A")
                        )
                    }
                    setOnClickListener {
                        prefs.orbBaseColor = c
                        rebuildSwatches()
                        refreshOrbPreview()
                    }
                }
                binding.orbSwatches.addView(dot)
            }
        }

        binding.sliderOrbAlpha.value = prefs.orbAlphaPct.toFloat().coerceIn(20f, 100f)
        binding.sliderOrbSaturation.value = prefs.orbSaturationPct.toFloat().coerceIn(0f, 150f)

        binding.sliderOrbAlpha.addOnChangeListener { _, v, _ ->
            prefs.orbAlphaPct = v.toInt()
            refreshOrbPreview()
        }
        binding.sliderOrbSaturation.addOnChangeListener { _, v, _ ->
            prefs.orbSaturationPct = v.toInt()
            refreshOrbPreview()
        }
        binding.btnOrbCustomColor.setOnClickListener {
            showCustomOrbColorDialog {
                rebuildSwatches()
                refreshOrbPreview()
            }
        }
        binding.btnOrbReset.setOnClickListener {
            prefs.orbBaseColor = 0xFFDCECE3.toInt()
            prefs.orbAlphaPct = 92
            prefs.orbSaturationPct = 100
            binding.sliderOrbAlpha.value = 92f
            binding.sliderOrbSaturation.value = 100f
            rebuildSwatches()
            refreshOrbPreview()
        }

        rebuildSwatches()
        refreshOrbPreview()
    }

    private fun refreshOrbPreview() {
        val alpha = prefs.orbAlphaPct
        val sat = prefs.orbSaturationPct
        binding.tvOrbAlpha.text = "水球透明度：$alpha%"
        binding.tvOrbSaturation.text = "水球飽和度：$sat%"
        binding.orbPreview.baseColor = prefs.orbBaseColor
        binding.orbPreview.alphaPct = alpha
        binding.orbPreview.saturationPct = sat
    }

    private fun showCustomOrbColorDialog(onPicked: () -> Unit) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(prefs.orbBaseColor, hsv)
        var hue = hsv[0]
        var sat = hsv[1].coerceIn(0.05f, 0.85f)
        var value = hsv[2].coerceIn(0.65f, 1.0f)

        val density = resources.displayMetrics.density
        val pad = (18f * density).toInt()
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, (8f * density).toInt(), pad, (4f * density).toInt())
        }

        val previewDot = android.view.View(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams((52f * density).toInt(), (52f * density).toInt()).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = (12f * density).toInt()
            }
        }

        fun currentColor(): Int = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))
        fun updateDot() {
            previewDot.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(currentColor())
                setStroke((1.5f * density).toInt(), android.graphics.Color.parseColor("#330F172A"))
            }
        }
        updateDot()

        val hueLabel = android.widget.TextView(this).apply {
            text = "色相 (Hue)"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, tw.bard.carradar.R.color.text_secondary))
            textSize = 13f
        }
        val hueSlider = com.google.android.material.slider.Slider(this).apply {
            valueFrom = 0f
            valueTo = 360f
            value = hue.coerceIn(0f, 360f)
            addOnChangeListener { _, v, _ ->
                hue = v
                updateDot()
            }
        }

        val briLabel = android.widget.TextView(this).apply {
            text = "明度 (Brightness)"
            setTextColor(ContextCompat.getColor(this@SettingsActivity, tw.bard.carradar.R.color.text_secondary))
            textSize = 13f
        }
        val briSlider = com.google.android.material.slider.Slider(this).apply {
            valueFrom = 0.65f
            valueTo = 1.0f
            value = value.coerceIn(0.65f, 1.0f)
            addOnChangeListener { _, v, _ ->
                value = v
                updateDot()
            }
        }

        container.addView(previewDot)
        container.addView(hueLabel)
        container.addView(hueSlider)
        container.addView(briLabel)
        container.addView(briSlider)

        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this, tw.bard.carradar.R.style.Theme_CarRadar_Dialog)
            .setTitle("自訂水球底色")
            .setView(container)
            .setPositiveButton("套用") { _, _ ->
                prefs.orbBaseColor = currentColor()
                onPicked()
            }
            .setNegativeButton("取消", null)
            .create()
        dialog.window?.setBackgroundDrawableResource(tw.bard.carradar.R.drawable.bg_glass_dialog)
        dialog.show()
    }
}
