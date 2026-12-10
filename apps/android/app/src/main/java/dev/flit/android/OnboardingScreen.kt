package dev.flit.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.flit.android.ui.AccentCapsule
import dev.flit.android.ui.FlitPalette
import dev.flit.android.ui.FrostField
import dev.flit.android.ui.GlassSurface
import dev.flit.android.ui.GlassThickness
import dev.flit.android.ui.IconTap
import dev.flit.android.ui.RadarGlyph
import dev.flit.android.ui.ShuffleGlyph

/** Longest name the engine will announce. */
private const val MAX_NAME_CHARS = 32

/**
 * The one question a fresh install asks before it starts listening.
 *
 * The receiver is not running behind this screen: [HomeViewModel.start] holds
 * it until a name is accepted, so the first announce already carries the name
 * the person chose. Nothing here asks for a permission, a folder or an update.
 */
@Composable
fun OnboardingScreen(
    draft: String,
    working: Boolean,
    error: String?,
    onChange: (String) -> Unit,
    onShuffle: () -> Unit,
    onBegin: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val scroll = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize()) {
        FrostField()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The question scrolls; the button stays pinned under it, so a
            // keyboard can never push the one way forward off the screen.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                GlassSurface(
                    modifier = Modifier.size(64.dp),
                    thickness = GlassThickness.Lens,
                    shape = CircleShape,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        RadarGlyph(tint = accent)
                    }
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "Name this phone",
                    style = MaterialTheme.typography.displaySmall,
                    color = ink,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "Other devices see this name when they find you. " +
                        "The key is what proves it is you.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.ink2,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(28.dp))

                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= MAX_NAME_CHARS) onChange(it) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Name") },
                    isError = error != null,
                    trailingIcon = {
                        IconTap(label = "Another name", onClick = onShuffle) {
                            ShuffleGlyph(tint = colors.ink2)
                        }
                    },
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = "You can change this later in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )

                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            AccentCapsule(
                label = if (working) "Starting\u2026" else "Start receiving",
                enabled = !working && draft.trim().isNotEmpty(),
                onClick = onBegin,
            )

            Spacer(Modifier.height(10.dp))
        }
    }
}
