package com.danilkinkin.buckwheat.settings

import com.danilkinkin.buckwheat.ui.PrimaryAction
import androidx.compose.ui.text.font.FontWeight

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danilkinkin.buckwheat.LocalWindowInsets
import com.danilkinkin.buckwheat.R
import com.danilkinkin.buckwheat.base.ImeAwareAlertDialog
import com.danilkinkin.buckwheat.base.LocalBottomSheetScrollState
import com.danilkinkin.buckwheat.base.SheetHeading
import com.danilkinkin.buckwheat.data.entities.RuleApplication
import com.danilkinkin.buckwheat.data.entities.TransactionRule
import com.danilkinkin.buckwheat.rules.RuleAction
import com.danilkinkin.buckwheat.rules.RuleActionType
import com.danilkinkin.buckwheat.rules.RuleCondition
import com.danilkinkin.buckwheat.rules.RuleField
import com.danilkinkin.buckwheat.rules.RuleJson
import com.danilkinkin.buckwheat.rules.RuleOperator
import com.danilkinkin.buckwheat.rules.RuleTemplate
import com.danilkinkin.buckwheat.rules.RuleTemplates
import java.text.SimpleDateFormat
import java.util.Locale

const val RULES_MANAGEMENT_SHEET = "rulesManagement"

// Editable form state for one rule (conditions/actions already decoded).
private data class RuleDraft(
    val id: Long? = null,
    val name: String = "",
    val description: String = "",
    val priority: String = "100",
    val isActive: Boolean = true,
    val conditions: List<RuleCondition> = listOf(
        RuleCondition(RuleField.AMOUNT, RuleOperator.GREATER_THAN, ""),
    ),
    val actions: List<RuleAction> = listOf(
        RuleAction(RuleActionType.SET_CATEGORY, ""),
    ),
)

private fun TransactionRule.toDraft(): RuleDraft = RuleDraft(
    id = id,
    name = name,
    description = description,
    priority = priority.toString(),
    isActive = isActive,
    conditions = RuleJson.decodeConditions(conditionsJson),
    actions = RuleJson.decodeActions(actionsJson),
)

@Composable
fun RulesManagementSheet(
    viewModel: RulesManagementViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val localBottomSheetScrollState = LocalBottomSheetScrollState.current
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val applications by viewModel.applications.collectAsStateWithLifecycle()
    val event by viewModel.event.collectAsStateWithLifecycle()

    var draft by remember { mutableStateOf<RuleDraft?>(null) }
    var showTemplates by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TransactionRule?>(null) }

    val navigationBarHeight = androidx.compose.ui.unit.max(
        LocalWindowInsets.current.calculateBottomPadding(),
        16.dp,
    )

    LaunchedEffect(event) {
        val message = when (event) {
            null -> null
            RulesEvent.RULE_SAVED -> context.getString(R.string.rules_saved)
            RulesEvent.RULE_DELETED -> context.getString(R.string.rules_deleted)
            RulesEvent.UNDONE -> context.getString(R.string.rules_undone)
            RulesEvent.UNDO_UNAVAILABLE -> context.getString(R.string.rules_undo_unavailable)
        }
        if (message != null) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.consumeEvent()
        }
    }

    Surface(Modifier.padding(top = localBottomSheetScrollState.topPadding)) {
        Column {
            SheetHeading(stringResource(R.string.rules_title))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = navigationBarHeight),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.rules_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PrimaryAction(onClick = { draft = RuleDraft() }) {
                            Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.rules_add))
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { showTemplates = !showTemplates }) {
                            Text(stringResource(R.string.rules_add_template))
                        }
                    }
                }

                if (showTemplates) {
                    items(RuleTemplates.all, key = { "template_${it.nameRes}" }) { template ->
                        TemplateRow(
                            template = template,
                            onAdd = {
                                viewModel.addTemplate(
                                    template = template,
                                    name = context.getString(template.nameRes),
                                    description = context.getString(template.descriptionRes),
                                )
                                showTemplates = false
                            },
                        )
                    }
                }

                if (rules.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.rules_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                }

                items(rules, key = { it.id }) { rule ->
                    RuleRow(
                        rule = rule,
                        onToggle = { viewModel.setActive(rule, it) },
                        onEdit = { draft = rule.toDraft() },
                        onDelete = { confirmDelete = rule },
                    )
                }

                item {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(
                        text = stringResource(R.string.rules_audit_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    if (applications.isEmpty()) {
                        Text(
                            text = stringResource(R.string.rules_audit_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                }

                items(applications, key = { it.id }) { application ->
                    AuditRow(application = application, onUndo = { viewModel.undo(application) })
                }
            }
        }
    }

    draft?.let { current ->
        RuleEditorDialog(
            initial = current,
            onDismiss = { draft = null },
            onSave = { edited ->
                viewModel.saveRule(
                    id = edited.id,
                    name = edited.name,
                    description = edited.description,
                    priority = edited.priority.toIntOrNull() ?: 100,
                    isActive = edited.isActive,
                    conditions = edited.conditions,
                    actions = edited.actions,
                )
                draft = null
            },
        )
    }

    confirmDelete?.let { rule ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.rules_delete_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.rules_delete_message, rule.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteRule(rule)
                        confirmDelete = null
                    },
                ) {
                    Text(stringResource(R.string.rules_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun TemplateRow(template: RuleTemplate, onAdd: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(template.nameRes),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(template.descriptionRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onAdd) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = stringResource(R.string.rules_add_template),
            )
        }
    }
}

@Composable
private fun RuleRow(
    rule: TransactionRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Switch(checked = rule.isActive, onCheckedChange = onToggle)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = rule.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.rules_priority_label, rule.priority),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onEdit) {
            Icon(
                painter = painterResource(R.drawable.ic_edit),
                contentDescription = stringResource(R.string.rules_edit),
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                painter = painterResource(R.drawable.ic_delete_forever),
                contentDescription = stringResource(R.string.rules_delete),
            )
        }
    }
}

@Composable
private fun AuditRow(application: RuleApplication, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = application.ruleName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (application.blocked) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.rules_audit_blocked),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Text(
                text = remember(application.appliedAt) {
                    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
                        .format(application.appliedAt)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val summary = remember(application.fieldsModifiedJson) {
                RuleJson.decodeChanges(application.fieldsModifiedJson)
                    .joinToString(", ") { change ->
                        "${change.field}: ${change.before ?: "-"} → ${change.after ?: "-"}"
                    }
            }
            if (summary.isNotEmpty()) {
                Text(text = summary, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!application.blocked && application.transactionUid != null) {
            IconButton(onClick = onUndo) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.rules_audit_undo),
                )
            }
        }
    }
}

@Composable
private fun RuleEditorDialog(
    initial: RuleDraft,
    onDismiss: () -> Unit,
    onSave: (RuleDraft) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial.name) }
    var priority by remember(initial) { mutableStateOf(initial.priority) }
    var conditions by remember(initial) { mutableStateOf(initial.conditions) }
    var actions by remember(initial) { mutableStateOf(initial.actions) }

    ImeAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (initial.id == null) R.string.rules_add else R.string.rules_edit,
                ),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.rules_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = priority,
                    onValueChange = { value -> priority = value.filter { it.isDigit() } },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.rules_priority_field)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                Text(
                    text = stringResource(R.string.rules_conditions_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                for (index in conditions.indices) {
                    val condition = conditions[index]
                    RuleConditionRow(
                        condition = condition,
                        onChange = { updated ->
                            conditions = conditions.toMutableList().also { it[index] = updated }
                        },
                        onDelete = {
                            conditions = conditions.filterIndexed { i, _ -> i != index }
                        },
                    )
                }
                TextButton(
                    onClick = {
                        conditions = conditions + RuleCondition(
                            RuleField.COMMENT,
                            RuleOperator.CONTAINS,
                            "",
                        )
                    },
                ) {
                    Text(stringResource(R.string.rules_add_condition))
                }

                Text(
                    text = stringResource(R.string.rules_actions_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                for (index in actions.indices) {
                    val action = actions[index]
                    RuleActionRow(
                        action = action,
                        onChange = { updated ->
                            actions = actions.toMutableList().also { it[index] = updated }
                        },
                        onDelete = {
                            actions = actions.filterIndexed { i, _ -> i != index }
                        },
                    )
                }
                TextButton(
                    onClick = {
                        actions = actions + RuleAction(RuleActionType.SET_CATEGORY, "")
                    },
                ) {
                    Text(stringResource(R.string.rules_add_action))
                }
            }
        },
        confirmButton = {
            val hasValidConditions = conditions.isNotEmpty() && conditions.all { it.value.isNotBlank() }
            val hasValidActions = actions.isNotEmpty() && actions.all {
                it.type == RuleActionType.BLOCK || it.value.isNotBlank()
            }
            TextButton(
                enabled = name.isNotBlank() && hasValidConditions && hasValidActions,
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            priority = priority,
                            conditions = conditions.map { it.copy(value = it.value.trim()) },
                            actions = actions.map { action ->
                                if (action.type == RuleActionType.BLOCK) action.copy(value = "")
                                else action.copy(value = action.value.trim())
                            },
                        )
                    )
                },
            ) {
                Text(stringResource(R.string.rules_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun RuleConditionRow(
    condition: RuleCondition,
    onChange: (RuleCondition) -> Unit,
    onDelete: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RuleDropdown(
                modifier = Modifier.weight(1f),
                selected = condition.field.name,
                options = ruleFieldOptions(),
                onSelect = { selected ->
                    RuleField.entries.firstOrNull { it.name == selected }
                        ?.let { onChange(condition.copy(field = it)) }
                },
            )
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.cancel),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            RuleDropdown(
                modifier = Modifier.weight(1f),
                selected = condition.operator.name,
                options = ruleOperatorOptions(),
                onSelect = { selected ->
                    RuleOperator.entries.firstOrNull { it.name == selected }
                        ?.let { onChange(condition.copy(operator = it)) }
                },
            )
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = condition.value,
                onValueChange = { onChange(condition.copy(value = it)) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.rules_value_hint)) },
                singleLine = true,
            )
        }
    }
}

@Composable
private fun RuleActionRow(
    action: RuleAction,
    onChange: (RuleAction) -> Unit,
    onDelete: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RuleDropdown(
            modifier = Modifier.weight(1f),
            selected = action.type.name,
            options = ruleActionOptions(),
            onSelect = { selected ->
                RuleActionType.entries.firstOrNull { it.name == selected }
                    ?.let { onChange(action.copy(type = it)) }
            },
        )
        Spacer(Modifier.width(8.dp))
        if (action.type != RuleActionType.BLOCK) {
            OutlinedTextField(
                value = action.value,
                onValueChange = { onChange(action.copy(value = it)) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.rules_value_hint)) },
                singleLine = true,
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        IconButton(onClick = onDelete) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.cancel),
            )
        }
    }
}

@Composable
private fun RuleDropdown(
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = options.firstOrNull { it.first == selected }?.second ?: selected,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun ruleFieldOptions(): List<Pair<String, String>> {
    val amount = stringResource(R.string.rules_field_amount)
    val type = stringResource(R.string.rules_field_type)
    val category = stringResource(R.string.rules_field_category)
    val merchant = stringResource(R.string.rules_field_merchant)
    val comment = stringResource(R.string.rules_field_comment)
    val account = stringResource(R.string.rules_field_account)
    val dayOfWeek = stringResource(R.string.rules_field_day_of_week)
    return listOf(
        RuleField.AMOUNT.name to amount,
        RuleField.TYPE.name to type,
        RuleField.CATEGORY.name to category,
        RuleField.MERCHANT.name to merchant,
        RuleField.COMMENT.name to comment,
        RuleField.ACCOUNT.name to account,
        RuleField.DAY_OF_WEEK.name to dayOfWeek,
    )
}

@Composable
private fun ruleOperatorOptions(): List<Pair<String, String>> {
    val equals = stringResource(R.string.rules_operator_equals)
    val notEquals = stringResource(R.string.rules_operator_not_equals)
    val contains = stringResource(R.string.rules_operator_contains)
    val notContains = stringResource(R.string.rules_operator_not_contains)
    val startsWith = stringResource(R.string.rules_operator_starts_with)
    val endsWith = stringResource(R.string.rules_operator_ends_with)
    val lessThan = stringResource(R.string.rules_operator_less_than)
    val greaterThan = stringResource(R.string.rules_operator_greater_than)
    val lessOrEqual = stringResource(R.string.rules_operator_less_or_equal)
    val greaterOrEqual = stringResource(R.string.rules_operator_greater_or_equal)
    val inList = stringResource(R.string.rules_operator_in)
    val notInList = stringResource(R.string.rules_operator_not_in)
    val isEmpty = stringResource(R.string.rules_operator_is_empty)
    val isNotEmpty = stringResource(R.string.rules_operator_is_not_empty)
    return listOf(
        RuleOperator.EQUALS.name to equals,
        RuleOperator.NOT_EQUALS.name to notEquals,
        RuleOperator.CONTAINS.name to contains,
        RuleOperator.NOT_CONTAINS.name to notContains,
        RuleOperator.STARTS_WITH.name to startsWith,
        RuleOperator.ENDS_WITH.name to endsWith,
        RuleOperator.LESS_THAN.name to lessThan,
        RuleOperator.GREATER_THAN.name to greaterThan,
        RuleOperator.LESS_OR_EQUAL.name to lessOrEqual,
        RuleOperator.GREATER_OR_EQUAL.name to greaterOrEqual,
        RuleOperator.IN.name to inList,
        RuleOperator.NOT_IN.name to notInList,
        RuleOperator.IS_EMPTY.name to isEmpty,
        RuleOperator.IS_NOT_EMPTY.name to isNotEmpty,
    )
}

@Composable
private fun ruleActionOptions(): List<Pair<String, String>> {
    val setCategory = stringResource(R.string.rules_action_set_category)
    val appendTag = stringResource(R.string.rules_action_append_tag)
    val removeTag = stringResource(R.string.rules_action_remove_tag)
    val setAccount = stringResource(R.string.rules_action_set_account)
    val block = stringResource(R.string.rules_action_block)
    return listOf(
        RuleActionType.SET_CATEGORY.name to setCategory,
        RuleActionType.APPEND_TAG.name to appendTag,
        RuleActionType.REMOVE_TAG.name to removeTag,
        RuleActionType.SET_ACCOUNT.name to setAccount,
        RuleActionType.BLOCK.name to block,
    )
}
