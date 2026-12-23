/*
 * About Zenith, and who made the data and pictures it uses.
 */
package io.github.lionblaze55.zenith.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun AboutPage(onClose: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("About Zenith", null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("Zenith is a free, open-source night sky guide. It draws about 99,000 stars, the Milky Way, the planets and the Moon, " +
                "88 constellations with their traditional figures and 1,500 galaxies, clusters and nebulae, all on your phone, " +
                "without an internet connection.",
                style = MaterialTheme.typography.bodyMedium, color = p.text.copy(alpha = 0.9f))
            SectionLabel("Made with")
            CREDITS.forEach { (title, body) ->
                Column(Modifier.padding(vertical = 7.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = p.textDim)
                }
            }
            SectionLabel("License")
            Text("Zenith's code is licensed under the GNU General Public License, version 3. The data and pictures keep their own " +
                "licenses listed above.",
                style = MaterialTheme.typography.bodySmall, color = p.textDim)
            SettingRow("Full credits on the website", "lionblaze55.github.io/zenith/wiki/Credits.html", onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://lionblaze55.github.io/zenith/wiki/Credits.html")))
            })
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

private val CREDITS = listOf(
    "HYG star database v4.1" to "David Nash (astronexus), CC BY-SA 4.0. Built from Hipparcos, Yale Bright Star and Gliese catalogs.",
    "Constellation figures, names and stories" to "Stellarium's \"modern\" sky culture, CC BY-SA 4.0.",
    "Constellation artwork" to "Johan Meuris, from Stellarium, Free Art License 1.3.",
    "Boundaries and deep-sky catalog" to "d3-celestial by Olaf Frohn, BSD 3-Clause.",
    "Milky Way panorama" to "Axel Mellinger, University of Potsdam, used with credit as permitted.",
    "Moon and Sun maps" to "Ruslan Kabatsayev from LROC WAC and SDO HMI data, CC BY-SA 4.0 (via Stellarium).",
    "Planet maps" to "Jupiter and Saturn by Askaniy Anpilogov and Björn Jónsson from NASA/JPL data, CC BY 3.0; Neptune by " +
        "ItzImcool, CC BY 4.0 (via Celestia). Mars courtesy NASA/JPL-Caltech; Mercury, Venus, Uranus and Pluto by Oleg Pluton and " +
        "Kexitt, CC BY 4.0 (via Stellarium).",
    "Astronomy" to "Jean Meeus, \"Astronomical Algorithms\"; E. M. Standish (JPL), \"Keplerian Elements for Approximate Positions " +
        "of the Major Planets\".",
    "Inter typeface" to "Rasmus Andersson and the Inter project authors, SIL Open Font License 1.1.",
)
