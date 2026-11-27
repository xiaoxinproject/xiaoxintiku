package com.example

import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.MainAppScreen
import com.example.ui.QuizViewModel
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
  private lateinit var viewModel: QuizViewModel

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    
    // Instantiate QuizViewModel using custom Factory
    viewModel = ViewModelProvider(
      this, 
      QuizViewModel.Factory(application)
    )[QuizViewModel::class.java]

    handleNfcIntent(intent)

    setContent {
      MyApplicationTheme {
        MainAppScreen(viewModel = viewModel)
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleNfcIntent(intent)
  }

  private fun handleNfcIntent(intent: Intent?) {
    if (intent == null) return
    val action = intent.action
    if (NfcAdapter.ACTION_NDEF_DISCOVERED == action ||
        NfcAdapter.ACTION_TECH_DISCOVERED == action ||
        NfcAdapter.ACTION_TAG_DISCOVERED == action) {
      
      val tag = intent.getParcelableExtra<Tag>(NfcAdapter.EXTRA_TAG)
      
      // Check if we are in NFC writing mode
      if (::viewModel.isInitialized) {
        val writeCode = viewModel.nfcWriteCode.value
        if (tag != null && writeCode != null) {
          val success = writeNdefTag(tag, writeCode)
          if (success) {
            Toast.makeText(this, "NFC 题库写入成功！", Toast.LENGTH_LONG).show()
            viewModel.setNfcWriteCode(null)
          } else {
            Toast.makeText(this, "NFC 题库写入失败，请换个标签重试！", Toast.LENGTH_LONG).show()
          }
          return
        }
      }

      // If not in writing mode, treat as reading mode
      val rawMsgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
      if (rawMsgs != null && rawMsgs.isNotEmpty()) {
        val msgs = rawMsgs.map { it as NdefMessage }
        for (msg in msgs) {
          for (record in msg.records) {
            val payload = record.payload
            if (payload != null && payload.size > 1) {
              val statusByte = payload[0].toInt()
              val isUtf8 = (statusByte and 0x80) == 0
              val langLen = statusByte and 0x3F
              val textEncoding = if (isUtf8) Charsets.UTF_8 else Charsets.UTF_16
              if (payload.size > 1 + langLen) {
                try {
                  val text = String(payload, 1 + langLen, payload.size - 1 - langLen, textEncoding)
                  if (::viewModel.isInitialized) {
                    viewModel.handleNfcShareCode(text)
                  }
                } catch (e: Exception) {
                  e.printStackTrace()
                }
              }
            }
          }
        }
      }
    }
  }

  private fun writeNdefTag(tag: Tag, data: String): Boolean {
    val record = createNdefTextRecord(data)
    val message = NdefMessage(arrayOf(record))
    return try {
      val ndef = Ndef.get(tag)
      if (ndef != null) {
        ndef.connect()
        if (!ndef.isWritable) {
          return false
        }
        if (ndef.maxSize < message.byteArrayLength) {
          return false
        }
        ndef.writeNdefMessage(message)
        true
      } else {
        val format = NdefFormatable.get(tag)
        if (format != null) {
          format.connect()
          format.format(message)
          true
        } else {
          false
        }
      }
    } catch (e: Exception) {
      e.printStackTrace()
      false
    }
  }

  private fun createNdefTextRecord(payloadStr: String): NdefRecord {
    val langBytes = java.util.Locale.CHINESE.language.toByteArray(Charsets.US_ASCII)
    val textBytes = payloadStr.toByteArray(Charsets.UTF_8)
    val status = langBytes.size.toByte()
    val payload = ByteArray(1 + langBytes.size + textBytes.size)
    payload[0] = status
    System.arraycopy(langBytes, 0, payload, 1, langBytes.size)
    System.arraycopy(textBytes, 0, payload, 1 + langBytes.size, textBytes.size)
    return NdefRecord(NdefRecord.TNF_WELL_KNOWN, NdefRecord.RTD_TEXT, ByteArray(0), payload)
  }
}
