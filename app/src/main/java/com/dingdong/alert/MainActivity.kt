package com.dingdong.alert

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var etUrl: EditText
    private lateinit var etKey: EditText
    private lateinit var etPkg: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        etUrl = findViewById(R.id.etUrl)
        etKey = findViewById(R.id.etKey)
        etPkg = findViewById(R.id.etPkg)
        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)

        etUrl.setText(prefs.serverUrl)
        etKey.setText(prefs.apiKey)
        etPkg.setText(prefs.packageFilter)

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            save()
            Sender.scheduleFlush(this) // 대기 중인 입금이 있으면 바로 다시 보냄
            toast("저장했어요")
            refresh()
        }
        findViewById<Button>(R.id.btnPermission).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        findViewById<Button>(R.id.btnBattery).setOnClickListener {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        findViewById<Button>(R.id.btnPing).setOnClickListener {
            save()
            io.execute {
                val msg = Sender.ping(prefs)
                runOnUiThread { toast(msg) }
            }
        }
        findViewById<Button>(R.id.btnParse).setOnClickListener {
            val d = TossParser.parse("20,000원 입금", "분당마수걸이 → 내 토스뱅크 통장")
            toast(if (d != null) "해석 결과: ${d.sender} / ${d.amount}원" else "해석에 실패했어요")
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun save() {
        prefs.serverUrl = etUrl.text.toString()
        prefs.apiKey = etKey.text.toString()
        prefs.packageFilter = etPkg.text.toString()
    }

    private fun refresh() {
        val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        val sb = StringBuilder()
        sb.append(if (listenerOn) "알림 접근: 켜짐 ✔" else "알림 접근: 꺼짐 ✖  (아래 '알림 접근 켜기'를 누르세요)").append('\n')
        sb.append(if (prefs.isConfigured) "서버 설정: 입력됨" else "서버 설정: 비어 있음").append('\n')
        val pending = prefs.getQueue().size
        if (pending > 0) sb.append("전송 대기: ${pending}건 (인터넷이 되면 자동으로 다시 보내요)")
        tvStatus.text = sb.toString().trim()

        val logs = prefs.getLogs()
        tvLog.text = if (logs.isEmpty()) "아직 감지한 입금이 없어요" else logs.joinToString("\n")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
