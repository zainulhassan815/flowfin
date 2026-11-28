package com.flowfin.feature.accounts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.flowfin.core.designsystem.component.BudgetProgress
import com.flowfin.core.designsystem.component.FlowFinAccountCard
import com.flowfin.core.designsystem.component.FlowFinEmptyState
import com.flowfin.core.designsystem.component.FlowFinIconButton
import com.flowfin.core.designsystem.component.FlowFinSectionEmptyHint
import com.flowfin.core.designsystem.component.FlowFinOutlinedButton
import com.flowfin.core.designsystem.icon.FlowFinIcons
import com.flowfin.core.designsystem.theme.FlowFinTheme
import com.flowfin.core.model.AccountId
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.resources.R
import com.flowfin.core.ui.AccountCardUi
import com.flowfin.core.ui.BudgetProgressUi
import com.flowfin.core.ui.CardId
import com.flowfin.core.ui.UiText
import com.flowfin.core.ui.asString
import com.flowfin.core.ui.categoryColor
import com.flowfin.core.ui.categoryIcon
import kotlin.uuid.Uuid

private val HORIZONTAL = 24.dp

@Composable
fun AccountsListScreen(
  state: AccountsListUiState,
  modifier: Modifier = Modifier,
  onAddAccount: () -> Unit = {},
  onAccountClick: (AccountId) -> Unit = {},
  onBudgetClick: (EnvelopeId) -> Unit = {},
  onSetBudget: () -> Unit = {},
) {
  Column(modifier.fillMaxSize().background(FlowFinTheme.colors.bg)) {
    AccountsTopBar()
    when (state) {
      AccountsListUiState.Loading -> Box(Modifier.weight(1f).fillMaxWidth())
      AccountsListUiState.Empty -> Box(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = HORIZONTAL),
        contentAlignment = Alignment.Center,
      ) {
        FlowFinEmptyState(
          eyebrow = stringResource(R.string.accounts_empty_eyebrow),
          title = stringResource(R.string.accounts_empty_title),
          body = stringResource(R.string.accounts_empty_body),
          actionLabel = stringResource(R.string.accounts_empty_action),
          onAction = onAddAccount,
        )
      }
      is AccountsListUiState.Content -> LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 96.dp),
      ) {
        item(key = "hero") { Hero(state) }
        val onCardClick: (CardId) -> Unit = { id ->
          when (id) {
            is CardId.Account -> onAccountClick(id.id)
            is CardId.Budget -> onBudgetClick(id.id)
          }
        }
        accountSection(R.string.accounts_section_real, state.realTotal, state.real, onCardClick, onAddAccount)
        budgetSection(state, onCardClick, onSetBudget)
      }
    }
  }
}

@Composable
private fun AccountsTopBar() {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .statusBarsPadding()
      .padding(start = HORIZONTAL, end = 14.dp, top = 12.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = stringResource(R.string.accounts_title),
      style = FlowFinTheme.typography.h2.copy(fontSize = 26.sp),
      color = FlowFinTheme.colors.text,
    )
  }
}

@Composable
private fun Hero(state: AccountsListUiState.Content) {
  val palette = FlowFinTheme.colors
  Column(Modifier.fillMaxWidth().padding(horizontal = HORIZONTAL, vertical = 16.dp)) {
    Text(
      text = stringResource(R.string.accounts_total_label).uppercase(),
      style = FlowFinTheme.typography.label,
      color = palette.textMute,
    )
    Row(modifier = Modifier.padding(top = 10.dp)) {
      Text(
        text = state.currency,
        modifier = Modifier.alignByBaseline(),
        style = FlowFinTheme.typography.h2.copy(fontSize = 22.sp, fontWeight = FontWeight.Light),
        color = palette.textMute,
      )
      Text(
        text = state.totalWhole,
        modifier = Modifier.alignByBaseline().padding(start = 8.dp),
        style = FlowFinTheme.typography.hero.copy(fontSize = 44.sp, lineHeight = 44.sp),
        color = palette.text,
      )
      Text(
        text = state.totalDecimal,
        modifier = Modifier.alignByBaseline().padding(start = 4.dp),
        style = FlowFinTheme.typography.monoNum.copy(fontSize = 20.sp, fontWeight = FontWeight.Light),
        color = palette.textMute,
      )
    }
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      BreakdownItem(stringResource(R.string.accounts_breakdown_real), state.realTotal)
      BreakdownDivider()
      BreakdownItem(stringResource(R.string.accounts_breakdown_budget), state.budgetTotal)
      BreakdownDivider()
      BreakdownItem(stringResource(R.string.accounts_breakdown_count), state.accountCount.toString())
    }
  }
}

@Composable
private fun BreakdownItem(label: String, value: String) {
  val palette = FlowFinTheme.colors
  Column {
    Text(label.uppercase(), style = FlowFinTheme.typography.caption.copy(fontSize = 10.sp, letterSpacing = 0.16.em), color = palette.textSoft)
    Text(value, modifier = Modifier.padding(top = 3.dp), style = FlowFinTheme.typography.caption.copy(fontSize = 13.sp), color = palette.text)
  }
}

@Composable
private fun BreakdownDivider() {
  Box(Modifier.width(1.dp).height(22.dp).background(FlowFinTheme.colors.border))
}

private fun LazyListScope.accountSection(
  @StringRes titleRes: Int,
  total: String,
  cards: List<AccountCardUi>,
  onCardClick: (CardId) -> Unit,
  onAdd: () -> Unit,
) {
  if (cards.isEmpty()) return
  item(key = "header-$titleRes") { SectionHeader(stringResource(titleRes), total) }
  items(cards, key = { "card-${it.id}" }) { card -> AccountCardItem(card, onCardClick) }
  item(key = "add-$titleRes") { SectionAction(stringResource(R.string.accounts_action_add), onAdd) }
}

private fun LazyListScope.budgetSection(
  state: AccountsListUiState.Content,
  onCardClick: (CardId) -> Unit,
  onSetBudget: () -> Unit,
) {
  val empty = state.budgets.isEmpty()
  item(key = "header-budget") {
    SectionHeader(
      title = stringResource(R.string.accounts_section_budget),
      total = if (empty) stringResource(R.string.accounts_budgets_total_empty) else state.budgetTotal,
      totalFaint = empty,
    )
  }
  if (empty) {
    item(key = "budgets-empty") {
      Box(Modifier.padding(horizontal = HORIZONTAL, vertical = 4.dp)) {
        FlowFinSectionEmptyHint(
          eyebrow = stringResource(R.string.accounts_budgets_empty_eyebrow),
          title = stringResource(R.string.accounts_budgets_empty_title),
          body = stringResource(R.string.accounts_budgets_empty_body),
          actionLabel = stringResource(R.string.accounts_budgets_empty_action),
          onAction = onSetBudget,
        )
      }
    }
  } else {
    items(state.budgets, key = { "card-${it.id}" }) { card -> AccountCardItem(card, onCardClick) }
    // Once the section is populated its empty-state link is gone, and the header's
    // "+" makes real accounts — so without this there is no route to a second budget.
    item(key = "budgets-add") { SectionAction(stringResource(R.string.accounts_budgets_add), onSetBudget) }
  }
}

/**
 * A section's own create-action, sitting under what it creates — the same outlined
 * button the Categories screen uses for "Add category", so every create-action in
 * the app is one shape. Its leading "+" is safe here: the mark is inside a labelled
 * button, not competing with the FAB's bare glyph.
 */
@Composable
private fun SectionAction(text: String, onClick: () -> Unit) {
  FlowFinOutlinedButton(
    onClick = onClick,
    text = text,
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = HORIZONTAL)
      .padding(top = 10.dp, bottom = 4.dp),
    leadingIcon = FlowFinIcons.Add,
  )
}

@Composable
private fun SectionHeader(title: String, total: String, totalFaint: Boolean = false) {
  val palette = FlowFinTheme.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = HORIZONTAL)
      .padding(top = 20.dp, bottom = 10.dp),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title.uppercase(),
      style = FlowFinTheme.typography.caption.copy(letterSpacing = 0.24.em),
      color = palette.textMute,
    )
    Text(
      text = total,
      style = FlowFinTheme.typography.caption.copy(fontSize = 11.sp, letterSpacing = 0.05.em),
      color = if (totalFaint) palette.textFaint else palette.text,
    )
  }
}

@Composable
private fun AccountCardItem(card: AccountCardUi, onCardClick: (CardId) -> Unit) {
  Box(Modifier.padding(horizontal = HORIZONTAL, vertical = 4.dp)) {
    FlowFinAccountCard(
      icon = categoryIcon(card.iconKey),
      name = card.name,
      meta = card.meta,
      balance = card.balanceWhole,
      decimal = card.balanceDecimal,
      tint = card.colorKey?.let { categoryColor(it) },
      dashedIcon = card.isBudget,
      progress = card.progress?.let {
        BudgetProgress(spent = it.spent, caption = it.caption.asString(), fraction = it.fraction)
      },
      onClick = { onCardClick(card.id) },
    )
  }
}

@Preview(name = "Accounts", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAccounts() = FlowFinTheme {
  AccountsListScreen(
    state = AccountsListUiState.Content(
      currency = "Rs",
      totalWhole = "47,000",
      totalDecimal = ".00",
      realTotal = "Rs 47,000",
      budgetTotal = "Rs 16,000",
      accountCount = 4,
      real = listOf(
        AccountCardUi(CardId.Account(AccountId(Uuid.random())), "Bank", "", "40,000", ".00", "bank", "bank", isBudget = false),
        AccountCardUi(CardId.Account(AccountId(Uuid.random())), "Cash", "", "7,000", ".00", "wallet", "cash", isBudget = false),
      ),
      budgets = listOf(
        AccountCardUi(
          CardId.Budget(EnvelopeId(Uuid.random())), "Food", "Bank", "9,500", ".00", "restaurant", "food", isBudget = true,
          progress = BudgetProgressUi(
            spent = "Rs 6,500",
            caption = UiText.Raw("of Rs 16,000 this month"),
            fraction = 0.41f,
          ),
        ),
      ),
    ),
  )
}

@Preview(name = "Accounts · no budgets", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAccountsNoBudgets() = FlowFinTheme {
  AccountsListScreen(
    state = AccountsListUiState.Content(
      currency = "Rs",
      totalWhole = "47,000",
      totalDecimal = ".00",
      realTotal = "Rs 47,000",
      budgetTotal = "Rs 0",
      accountCount = 2,
      real = listOf(
        AccountCardUi(CardId.Account(AccountId(Uuid.random())), "Bank", "", "40,000", ".00", "bank", "bank", isBudget = false),
        AccountCardUi(CardId.Account(AccountId(Uuid.random())), "Cash", "", "7,000", ".00", "wallet", "cash", isBudget = false),
      ),
      budgets = emptyList(),
    ),
  )
}

@Preview(name = "Accounts · empty", backgroundColor = 0xFF08080A, showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewAccountsEmpty() = FlowFinTheme {
  AccountsListScreen(state = AccountsListUiState.Empty)
}
