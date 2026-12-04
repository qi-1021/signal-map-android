package io.github.qi1021.signalmap.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import io.github.qi1021.signalmap.model.Carrier
import io.github.qi1021.signalmap.model.Rat
import io.github.qi1021.signalmap.model.TelephonySnapshot

class TelephonyRepository(private val context: Context) {
    private val telephony = context.getSystemService(TelephonyManager::class.java)

    fun hasPhonePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun snapshot(): TelephonySnapshot {
        if (!hasPhonePermission()) {
            return TelephonySnapshot(error = "缺少电话状态权限")
        }
        val tm = telephony ?: return TelephonySnapshot(error = "设备不支持电话服务")
        val defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
        val dataTm = if (defaultDataSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            tm.createForSubscriptionId(defaultDataSubId)
        } else {
            tm
        }
        val info = runCatching {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            sm?.activeSubscriptionInfoList?.firstOrNull { it.subscriptionId == defaultDataSubId }
        }.getOrNull()
        val mccMnc = info?.let { "${it.mccString.orEmpty()}${it.mncString.orEmpty()}" }
            ?.takeIf { it.length >= 5 }
            ?: dataTm.simOperator.orEmpty()
        val carrierName = info?.carrierName?.toString().orEmpty()
            .ifBlank { dataTm.simOperatorName.orEmpty() }
        val slot = info?.simSlotIndex ?: 0

        val networkType = runCatching { dataTm.dataNetworkType }.getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
        val cellInfo = runCatching { dataTm.allCellInfo }.getOrNull().orEmpty()
        val hasNr = cellInfo.any { it is CellInfoNr }
        val rat = when {
            networkType == TelephonyManager.NETWORK_TYPE_NR -> Rat.NR_SA
            networkType == TelephonyManager.NETWORK_TYPE_LTE && hasNr -> Rat.NR_NSA
            networkType == TelephonyManager.NETWORK_TYPE_LTE -> Rat.LTE
            networkType == TelephonyManager.NETWORK_TYPE_UNKNOWN && hasNr -> Rat.NR_NSA
            else -> Rat.UNKNOWN
        }
        val signal = runCatching { dataTm.signalStrength }.getOrNull()
        val signalDetails = readSignal(signal, rat)
        val band = readBand(cellInfo, rat)
        val dataEnabled = runCatching { dataTm.isDataEnabled }.getOrDefault(false)

        return TelephonySnapshot(
            carrier = carrierFromMccMnc(mccMnc, carrierName),
            carrierMccMnc = mccMnc,
            carrierName = carrierName,
            simSlot = slot,
            rat = rat,
            band = band,
            rsrpDbm = signalDetails.rsrp,
            rsrqDb = signalDetails.rsrq,
            sinrDb = signalDetails.sinr,
            signalLevel = signalDetails.level,
            networkOperator = runCatching { dataTm.networkOperator }.getOrDefault("").orEmpty(),
            dataEnabled = dataEnabled,
        )
    }

    private fun readSignal(signal: android.telephony.SignalStrength?, rat: Rat): SignalDetails {
        if (signal == null) return SignalDetails()
        val strengths = runCatching { signal.cellSignalStrengths }.getOrNull().orEmpty()
        if (rat == Rat.NR_SA || rat == Rat.NR_NSA) {
            val nr = strengths.firstOrNull { it is CellSignalStrengthNr } as? CellSignalStrengthNr
            if (nr != null) {
                return SignalDetails(
                    rsrp = nr.ssRsrp.takeIf { it in -200..-30 },
                    rsrq = nr.ssRsrq.takeIf { it in -50..30 }?.toDouble(),
                    sinr = nr.ssSinr.takeIf { it in -50..50 }?.toDouble(),
                    level = nr.level,
                )
            }
        }
        val lte = strengths.firstOrNull { it is CellSignalStrengthLte } as? CellSignalStrengthLte
        if (lte != null) {
            return SignalDetails(
                rsrp = lte.rsrp.takeIf { it in -200..-30 },
                rsrq = lte.rsrq.takeIf { it in -50..30 }?.toDouble(),
                sinr = lte.rssnr.takeIf { it in -50..50 }?.toDouble(),
                level = lte.level,
            )
        }
        return SignalDetails(level = signal.level)
    }

    private fun readBand(cellInfo: List<android.telephony.CellInfo>, rat: Rat): String? {
        if (Build.VERSION.SDK_INT < 30) return null
        val registered = cellInfo.firstOrNull { it.isRegistered }
        return try {
            when (registered) {
                is CellInfoNr -> (registered.cellIdentity as? CellIdentityNr)?.bands
                    ?.takeIf { it.isNotEmpty() }?.joinToString(",") { "n$it" }
                is CellInfoLte -> (registered.cellIdentity as? CellIdentityLte)?.bands
                    ?.takeIf { it.isNotEmpty() }?.joinToString(",") { "B$it" }
                else -> null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun carrierFromMccMnc(mccMnc: String, name: String): Carrier = when (mccMnc) {
        "46000", "46002", "46004", "46007", "46008" -> Carrier.CMCC
        "46001", "46006", "46009" -> Carrier.CU
        "46003", "46005", "46011" -> Carrier.CT
        "46015" -> Carrier.CBN
        else -> when {
            name.contains("移动") -> Carrier.CMCC
            name.contains("联通") -> Carrier.CU
            name.contains("电信") -> Carrier.CT
            name.contains("广电") -> Carrier.CBN
            else -> Carrier.UNKNOWN
        }
    }

    private data class SignalDetails(
        val rsrp: Int? = null,
        val rsrq: Double? = null,
        val sinr: Double? = null,
        val level: Int? = null,
    )
}
