package cn.nfctoolbox.zeroui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.PressFeedback
import com.zeroui.kit.components.SectionTitle
import com.zeroui.kit.components.Text
import cn.nfctoolbox.R
import cn.nfctoolbox.zeroui.update.openDownload
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One project this app is built on or directly references. */
private data class ReferencedProject(
    val name: String,
    val author: String,
    val url: String,
    val roleRes: Int,
    val purposeRes: Int,
    val license: String,
)

/**
 * The projects this app directly stands on, listed with author, purpose and
 * license so every open-source author stays credited. The original template
 * comes first.
 */
private val ReferencedProjects = listOf(
    ReferencedProject(
        name = "ZeroUI",
        author = "Xocio",
        url = "https://github.com/Xocio/ZeroUI",
        roleRes = R.string.reference_role_base,
        purposeRes = R.string.reference_purpose_zeroui,
        license = "Apache-2.0",
    ),
    ReferencedProject(
        name = "SukiSU",
        author = "shirkneko",
        url = "https://git.zako.shirkneko.top:20004/shirkneko/SukiSU",
        roleRes = R.string.reference_role_style,
        purposeRes = R.string.reference_purpose_sukisu,
        license = "GPL-3.0",
    ),
    ReferencedProject(
        name = "Miuix",
        author = "yukonga",
        url = "https://github.com/compose-miuix-ui/miuix",
        roleRes = R.string.reference_role_style,
        purposeRes = R.string.reference_purpose_miuix,
        license = "Apache-2.0",
    ),
    ReferencedProject(
        name = "Backdrop",
        author = "kyantm",
        url = "https://github.com/Kyant0/AndroidLiquidGlass",
        roleRes = R.string.reference_role_style,
        purposeRes = R.string.reference_purpose_backdrop,
        license = "Apache-2.0",
    ),
    ReferencedProject(
        name = "Shapes",
        author = "kyantm",
        url = "https://github.com/Kyant0/AndroidLiquidGlass",
        roleRes = R.string.reference_role_style,
        purposeRes = R.string.reference_purpose_shapes,
        license = "Apache-2.0",
    ),
)

/** Referenced projects list. */
@Composable
fun ReferencesPage(pad: PaddingValues) {
    val context = LocalContext.current
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = pad) {
        item { Spacer(Modifier.height(8.dp)) }
        item { SectionTitle(stringResource(R.string.references_title)) }
        items(ReferencedProjects, key = { it.name }) { project ->
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                pressFeedbackType = PressFeedback.Sink,
                showIndication = true,
                onClick = { openDownload(context, project.url) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = project.name,
                        modifier = Modifier.weight(1f),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = project.license,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(project.roleRes),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(project.purposeRes),
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.contributor_role_author) + " · " + project.author,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
