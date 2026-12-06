package com.example.service

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Leitura de texto de uma FOTO escolhida pelo motorista (Rodada 5,
 * 06/12/2026: a captura automática de tela por MediaProjection foi
 * removida — pesava no tablet de 4 GB e lia sem parar. O que ficou é só
 * este caminho manual: o motorista escolhe um print na tela do app e o
 * Leitor lê a oferta dele, uma vez só, sem loop e sem serviço em segundo
 * plano. O modelo do ML Kit só baixa/usa quando ele escolhe a foto.)
 */
object OcrHelper {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeUri(context: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        return runRecognition(image)?.text.orEmpty()
    }

    private suspend fun runRecognition(image: InputImage): Text? {
        return suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) {
                        cont.resume(result)
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resume(null)
                    }
                }
        }
    }
}
