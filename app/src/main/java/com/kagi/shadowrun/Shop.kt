package com.kagi.shadowrun

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tek resimli karakterlerde koşma hareketi, resmin aynalanmasıyla yapılır. */
enum class GameCharacter(
    val id: String,
    val title: String,
    val price: Int,
    val frames: List<Int>,
    val dark: Boolean = false
) {
    BOY("boy", "Boy", 0, listOf(R.drawable.player_run_x, R.drawable.player_run_y)),
    GIRL("girl", "Girl", 0, listOf(R.drawable.player_bayan_back_3), dark = true),
    BLAZE("blaze", "Blaze", 300, listOf(R.drawable.player_blaze_x, R.drawable.player_blaze_y)),
    CRIMSON("crimson", "Crimson", 500, listOf(R.drawable.player_crimson)),
    FROST("frost", "Frost", 800, listOf(R.drawable.player_ice)),
    GOLD("gold", "Gold", 1200, listOf(R.drawable.player_gold_x, R.drawable.player_gold_y));

    companion object {
        fun byId(id: String?) = entries.firstOrNull { it.id == id } ?: BOY
    }
}

enum class Upgrade(val key: String, val title: String, val description: String) {
    AMMO("upgrade_ammo", "Ammo Belt", "+2 starting ammo per level"),
    POWER("upgrade_power", "Power Time", "Powers last 2 seconds longer per level"),
    SHIELD("upgrade_shield", "Strong Shield", "Shield loses less energy on hits")
}

val UPGRADE_PRICES = listOf(100, 200, 350, 500, 800)

@Composable
fun ShopScreen(
    coins: Int,
    selected: GameCharacter,
    owned: Set<String>,
    upgradeLevels: Map<Upgrade, Int>,
    sprites: Map<Int, ImageBitmap>,
    onCharacter: (GameCharacter) -> Unit,
    onUpgrade: (Upgrade) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0E20))
            .safeDrawingPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SHOP", color = Color.Yellow, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            CoinText(coins, 20)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GameCharacter.entries.chunked(3).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowItems.forEach { c ->
                        val isOwned = c.price == 0 || c.id in owned
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .background(Color(0xFF1C1F42), RoundedCornerShape(14.dp))
                                .border(
                                    2.dp,
                                    if (c == selected) Color.Yellow else Color.Transparent,
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Canvas(Modifier.size(96.dp)) {
                                drawSprite(
                                    sprites[c.frames[0]], size.width / 2f, size.height / 2f, size.height,
                                    colorFilter = if (c.dark) softBrightFilter else vividFilter
                                )
                            }
                            Text(c.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            ShopButton(
                                when {
                                    c == selected -> "SELECTED"
                                    isOwned -> "SELECT"
                                    else -> "${c.price}"
                                },
                                enabled = c != selected && (isOwned || coins >= c.price),
                                isPrice = !isOwned
                            ) { onCharacter(c) }
                        }
                    }
                }
            }
            Text("UPGRADES", color = Color(0xFF00E5FF), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Upgrade.entries.forEach { upgrade ->
                val level = upgradeLevels[upgrade] ?: 0
                val price = UPGRADE_PRICES.getOrNull(level)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1C1F42), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${upgrade.title}  $level/${UPGRADE_PRICES.size}",
                            color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold
                        )
                        Text(upgrade.description, color = Color.LightGray, fontSize = 12.sp)
                    }
                    ShopButton(
                        price?.toString() ?: "MAX",
                        enabled = price != null && coins >= price,
                        isPrice = price != null
                    ) { onUpgrade(upgrade) }
                }
            }
        }
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Yellow),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(vertical = 12.dp)
        ) { Text("BACK", color = Color.Black, fontSize = 18.sp) }
    }
}

@Composable
private fun ShopButton(text: String, enabled: Boolean, isPrice: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF00C853),
            disabledContainerColor = Color(0xFF3A3D5C)
        ),
        modifier = Modifier.height(36.dp)
    ) {
        if (isPrice) CoinText(text.toInt(), 14)
        else Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Altın simgesi ve sayı. */
@Composable
fun CoinText(amount: Int, fontSize: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size((fontSize * 0.9f).dp)) {
            drawCircle(Color(0xFFB26A00))
            drawCircle(Color(0xFFFFD700), radius = size.minDimension * 0.4f)
        }
        Text(" $amount", color = Color(0xFFFFD700), fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}
