package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import com.example.domain.ManualAccept
import java.util.Locale

/**
 * Região do aceite pelo GPS (Rodada 6, botão "Aceitei").
 *
 * Leve de propósito, para o Tab A9 com 4 GB de RAM:
 * - Só lê a ÚLTIMA localização conhecida do sistema
 *   ([LocationManager.getLastKnownLocation]) — não liga o GPS, não pede
 *   atualização de posição, não roda nada em segundo plano e não usa
 *   internet nova (nada de Play Services / FusedLocation aqui).
 * - Se não houver permissão, não houver localização ou o Geocoder não
 *   resolver o nome, devolve null — e o botão funciona mesmo assim, só
 *   sem região. Nunca trava e nunca atrasa o aceite.
 * - Localização com mais de 15 minutos é descartada: pode ser de outro
 *   lugar (ex.: de casa, de manhã) e marcaria a região errada.
 *
 * CHAMAR SEMPRE FORA DA THREAD PRINCIPAL (o Geocoder pode bloquear):
 * o toque no botão já roda em Dispatchers.IO no [OverlayHudManager].
 */
object AcceptLocation {

    /** Localização mais velha que isso é de outro lugar — descartar. */
    const val MAX_LOCATION_AGE_MILLIS: Long = 15 * 60 * 1000L

    fun lastKnownRegion(context: Context): ManualAccept.AcceptRegion? {
        return try {
            if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return null
            }
            val locationManager =
                context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                    ?: return null
            val location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: return null
            val ageMillis = System.currentTimeMillis() - location.time
            if (ageMillis < 0L || ageMillis > MAX_LOCATION_AGE_MILLIS) return null
            val latitude = location.latitude
            val longitude = location.longitude
            if (latitude == 0.0 && longitude == 0.0) return null
            ManualAccept.AcceptRegion(
                name = resolvePlaceName(context, latitude, longitude),
                latitude = latitude,
                longitude = longitude
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Nome do lugar (bairro, senão cidade) pelo Geocoder do sistema.
     * Pode falhar (sem backend, sem rede, offline): nesse caso o nome
     * fica vazio e só as coordenadas são guardadas.
     */
    private fun resolvePlaceName(context: Context, latitude: Double, longitude: Double): String {
        return try {
            if (!Geocoder.isPresent()) return ""
            val geocoder = Geocoder(context, Locale("pt", "BR"))
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(latitude, longitude, 1)
            val address = addresses?.firstOrNull() ?: return ""
            (address.subLocality?.takeIf { it.isNotBlank() }
                ?: address.locality?.takeIf { it.isNotBlank() }
                ?: address.subAdminArea?.takeIf { it.isNotBlank() }
                ?: "").trim()
        } catch (_: Exception) {
            ""
        }
    }
}
