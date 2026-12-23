package com.bedrockforge.studio.ui.validation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bedrockforge.engine.model.Severity
import com.bedrockforge.engine.model.ValidationReport
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.engine.validation.PackValidator
import com.bedrockforge.studio.ui.AppNavigator
import com.bedrockforge.studio.ui.ForgeViewModel
import com.bedrockforge.studio.ui.components.ForgeButton
import com.bedrockforge.studio.ui.components.ForgeCard
import com.bedrockforge.studio.ui.components.ForgeTopBar
import com.bedrockforge.studio.ui.components.StatusPill
import com.bedrockforge.studio.ui.theme.ForgeColors
import java.io.File

@Composable
fun ValidationScreen(vm: ForgeViewModel, navigator: AppNavigator, projectId: String) {
    val project = remember(projectId, vm.projects.value) { vm.loadProject(projectId) }
    var report by remember(projectId) {
        mutableStateOf(runCatching { vm.container.projects.validate(projectId) }.getOrNull())
    }

    fun rerun() {
        report = runCatching { vm.container.projects.validate(projectId) }.getOrNull()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ForgeTopBar("Pack Validator", project?.displayName ?: "Project", onBack = {
                vm.container.projects.clearValidationStage(projectId)
                navigator.pop()
            }, actions = {
                androidx.compose.material3.IconButton(onClick = { rerun() }) {
                    androidx.compose.material3.Icon(Icons.Default.Refresh, "Re-run", tint = ForgeColors.Text)
                }
            })
        }
        val r = report
        if (r == null) {
            item {
                ForgeCard {
                    Text("Validation could not run. Check that the project directory is readable.",
                        color = ForgeColors.Danger, fontSize = 13.sp)
                }
            }
        } else {
            item {
                ForgeCard(accent = true) {
                    Text(if (r.isValid) "Ready for Export" else "Issues Found",
                        color = if (r.isValid) ForgeColors.Success else ForgeColors.Danger,
                        fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("${r.errors.size} errors · ${r.warnings.size} warnings · ${r.issues.size - r.errors.size - r.warnings.size} info · ${r.checkedFiles} files checked",
                        color = ForgeColors.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    ForgeButton("Re-run Validation", icon = Icons.Default.Refresh,
                        primary = false, modifier = Modifier.fillMaxWidth()) { rerun() }
                }
            }
            if (r.issues.isEmpty()) {
                item {
                    ForgeCard {
                        Text("All structural checks passed for this project's generated pack.",
                            color = ForgeColors.Success, fontSize = 13.sp)
                    }
                }
            }
            items(r.issues, key = { "${it.file}:${it.code}:${it.description}" }) { issue ->
                val color = when (issue.severity) {
                    Severity.ERROR -> ForgeColors.Danger
                    Severity.WARNING -> ForgeColors.Warning
                    Severity.INFO -> ForgeColors.Muted
                }
                ForgeCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(issue.severity.name, color)
                        Spacer(Modifier.width(8.dp))
                        Text(issue.code, color = ForgeColors.Muted, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(issue.file + if (issue.line > 0) " (line ${issue.line}, col ${issue.column})" else "",
                        color = LocalAccent(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(issue.description, color = ForgeColors.Text, fontSize = 12.sp, lineHeight = 17.sp)
                    issue.suggestedFix?.let { fix ->
                        Spacer(Modifier.height(4.dp))
                        Text("Fix: $fix", color = ForgeColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    if (issue.autoRepairable) {
                        Spacer(Modifier.height(8.dp))
                        ForgeButton("Auto-Repair (safe)", primary = false) {
                            val stage = File(vm.container.projects.projectDir(projectId), ".validation_stage")
                            val repaired = PackValidator.autoRepair(stage, issue)
                            if (repaired && issue.file in DefinitionStore.MANAGED) {
                                val fixed = File(stage, issue.file).readText()
                                vm.container.projects.saveDefinition(projectId, issue.file, fixed)
                                rerun()
                                navigator.notify("Repaired ${issue.file}")
                            } else {
                                navigator.notify("Manifest is regenerated on build; update project metadata in Settings/Project")
                            }
                            vm.container.projects.clearValidationStage(projectId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalAccent() = com.bedrockforge.studio.ui.theme.LocalForgeTheme.current.accent.primary
