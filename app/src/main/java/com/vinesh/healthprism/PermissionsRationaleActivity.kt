package com.vinesh.healthprism

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vinesh.healthprism.ui.theme.HealthPrismTheme

class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HealthPrismTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("HealthPrism Privacy & Data Use", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "HealthPrism reads your Health Connect metrics (sleep, HRV, heart rate, SpO₂, skin & body temperature, respiratory rate, steps, calories, distance, workouts, VO₂ max, BMR, floors, hydration, nutrition, weight, and blood glucose) strictly on your device to compare Samsung Health and Google Health side-by-side.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "• Read-only: HealthPrism never modifies or deletes Health Connect data.\n" +
                                "• 100% local: All daily summaries and 30-day baselines stay in local SQLite storage on your phone.\n" +
                                "• Zero cloud servers, zero tracking, zero ads.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { finish() }) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}
