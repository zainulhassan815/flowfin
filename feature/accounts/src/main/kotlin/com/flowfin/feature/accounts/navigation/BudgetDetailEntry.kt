package com.flowfin.feature.accounts.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.flowfin.core.model.EnvelopeId
import com.flowfin.core.navigation.AddTransactionRoute
import com.flowfin.core.navigation.BudgetDetailRoute
import com.flowfin.core.navigation.Navigator
import com.flowfin.feature.accounts.AccountDetailScreen
import com.flowfin.feature.accounts.BudgetDetailViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/** A budget's detail reuses Account detail's screen: same hero, strip and ledger. */
fun EntryProviderScope<NavKey>.budgetDetailEntry(navigator: Navigator) {
  entry<BudgetDetailRoute> { route ->
    val envelopeId = EnvelopeId(Uuid.parse(route.envelopeId))
    val viewModel = koinViewModel<BudgetDetailViewModel> { parametersOf(envelopeId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AccountDetailScreen(
      state = state,
      onBack = { navigator.goBack() },
      onAddTransaction = { navigator.navigate(AddTransactionRoute) },
    )
  }
}
