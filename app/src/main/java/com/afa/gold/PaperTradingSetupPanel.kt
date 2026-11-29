package com.afa.gold

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.afa.gold.core.PaperInstrumentSpec
import com.afa.gold.core.PaperTradingConfig
import com.afa.gold.core.PaperTradingConfigStore
import java.math.BigDecimal

@Composable
fun PaperTradingSetupPanel(
    initialConfig: PaperTradingConfig?,
    store: PaperTradingConfigStore,
    onSaved: (PaperTradingConfig) -> Unit
) {
    val labels = listOf(
        "Starting virtual balance", "Account currency", "Contract multiplier",
        "Commission per lot / side", "Fees per lot / side", "Maximum open positions",
        "Maximum aggregate volume", "Instrument symbol", "Minimum volume",
        "Maximum volume", "Volume step", "Tick size", "Tick value per lot", "Quote currency"
    )
    val spec = initialConfig?.instrumentSpec
    val defaults = listOf(
        initialConfig?.startingBalance?.toPlainString().orEmpty(),
        initialConfig?.currency ?: "USD",
        initialConfig?.contractMultiplier?.toPlainString().orEmpty(),
        initialConfig?.commissionPerLotPerSide?.toPlainString() ?: "0",
        initialConfig?.feesPerLotPerSide?.toPlainString() ?: "0",
        initialConfig?.maxOpenPositions?.toString() ?: "20",
        initialConfig?.maxAggregateVolume?.toPlainString() ?: "1",
        spec?.symbol.orEmpty(),
        spec?.volumeMinimum?.toPlainString().orEmpty(),
        spec?.volumeMaximum?.toPlainString().orEmpty(),
        spec?.volumeStep?.toPlainString().orEmpty(),
        spec?.tickSize?.toPlainString().orEmpty(),
        spec?.tickValuePerLot?.toPlainString().orEmpty(),
        spec?.quoteCurrency.orEmpty()
    )
    var values by remember(initialConfig) { mutableStateOf(defaults) }
    var status by remember(initialConfig) {
        mutableStateOf(if (initialConfig == null) "ENTER VERIFIED INSTRUMENT METADATA TO ENABLE THE ENGINE" else "CONFIGURATION SAVED • LOCAL PAPER ENGINE")
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202326))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("PAPER ENGINE SETUP", color = Color(0xFFD8AE48), fontSize = 13.sp)
            Text(
                "Use exact contract and volume rules supplied by your broker. AFA does not assume an XAUUSD multiplier, tick value or volume limits.",
                color = Color(0xFF9AA0A6), fontSize = 10.sp
            )
            values.forEachIndexed { index, value ->
                OutlinedTextField(
                    value = value,
                    onValueChange = { next ->
                        values = values.toMutableList().also { it[index] = next }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(labels[index]) },
                    singleLine = true,
                    shape = RoundedCornerShape(9.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFD8AE48),
                        unfocusedBorderColor = Color(0xFF9B7040),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        cursorColor = Color(0xFFD8AE48)
                    )
                )
            }
            Button(
                onClick = {
                    runCatching {
                        val multiplier = values[2].trim().toBigDecimal()
                        val instrument = PaperInstrumentSpec(
                            symbol = values[7].trim(),
                            contractMultiplier = multiplier,
                            volumeMinimum = values[8].trim().toBigDecimal(),
                            volumeMaximum = values[9].trim().toBigDecimal(),
                            volumeStep = values[10].trim().toBigDecimal(),
                            tickSize = values[11].trim().toBigDecimal(),
                            tickValuePerLot = values[12].trim().toBigDecimal(),
                            quoteCurrency = values[13].trim()
                        )
                        PaperTradingConfig(
                            startingBalance = values[0].trim().toBigDecimal(),
                            currency = values[1].trim(),
                            contractMultiplier = multiplier,
                            commissionPerLotPerSide = values[3].trim().toBigDecimal(),
                            feesPerLotPerSide = values[4].trim().toBigDecimal(),
                            maxOpenPositions = values[5].trim().toInt(),
                            maxAggregateVolume = values[6].trim().toBigDecimal(),
                            instrumentSpec = instrument
                        ).also(store::save)
                    }.onSuccess {
                        onSaved(it)
                        status = "SAVED • ENGINE INITIALIZED • SNAPSHOT RESTORED IF AVAILABLE"
                    }.onFailure {
                        status = "NOT SAVED • " + (it.message ?: "INVALID SETTINGS")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD8AE48),
                    contentColor = Color(0xFF101214)
                )
            ) {
                Text("SAVE SETTINGS & INITIALIZE PAPER ENGINE")
            }
            Text(status, color = Color(0xFFD8AE48), fontSize = 9.sp)
            Text(
                "PAPER ONLY • fresh verified quote required • no live broker orders",
                color = Color(0xFF9AA0A6), fontSize = 9.sp
            )
        }
    }
}
