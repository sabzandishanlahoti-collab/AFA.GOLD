package com.afa.gold

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Gold = Color(0xFFD8AE48)
private val Panel = Color(0xFF202326)
private val Background = Color(0xFF101214)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AfaGoldScreen() }
    }
}

@Composable
fun AfaGoldScreen() {
    MaterialTheme {
        Column(
            modifier = Modifier.fillMaxSize().background(Background).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("AFA GOLD", fontSize = 30.sp, color = Gold)
            Text("ALPARI CONNECTIVITY FOUNDATION", color = Color.LightGray)
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("MARKET", color = Gold)
                    Text("Symbol: XAUUSD", color = Color.White)
                    Text("Feed: NOT CONNECTED", color = Color.White)
                    Text("Broker: ALPARI (bridge pending)", color = Color.White)
                    Text("Decision: WAIT", color = Color.White)
                    Text("Live execution: DISABLED", color = Color.White)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("ENGINE STATUS", color = Gold)
            listOf("FLOW", "LIQUIDITY", "STRUCTURE", "VOLATILITY", "SNIPER", "RISK").forEach { engine ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    colors = CardDefaults.cardColors(containerColor = Panel)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(engine, color = Color.White)
                        Text("STANDBY", color = Color.Gray)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Foundation build • No live feed or order routing", color = Color.Gray)
        }
    }
}
