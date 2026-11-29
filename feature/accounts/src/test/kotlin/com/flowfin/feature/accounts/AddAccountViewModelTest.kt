package com.flowfin.feature.accounts

import app.cash.turbine.test
import com.flowfin.core.domain.usecase.CreateRealAccount
import com.flowfin.core.designsystem.component.CalculatorKey
import com.flowfin.core.model.AccountSubtype
import com.flowfin.core.model.Money
import com.flowfin.core.ui.MoneyFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddAccountViewModelTest {

  @BeforeTest fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())

  @AfterTest fun tearDown() = Dispatchers.resetMain()

  // 30 Nov 2026, mid-afternoon in Karachi.
  private val now = Instant.parse("2026-11-30T10:00:00Z")
  private val zone = TimeZone.of("Asia/Karachi")

  private fun viewModel(repo: FakeAccountRepository) =
    AddAccountViewModel(CreateRealAccount(repo, FixedClock(now)), repo, MoneyFormatter(), FixedClock(now), zone)

  /** uiState only updates while collected (WhileSubscribed), so tests that read
   *  `.value` keep a collector running. */
  private fun kotlinx.coroutines.test.TestScope.collect(vm: AddAccountViewModel) =
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

  @Test
  fun `name starts blank so save is disabled`() = runTest {
    viewModel(FakeAccountRepository()).uiState.test {
      val state = awaitItem()
      assertEquals(NameError.Blank, state.nameError)
      assertFalse(state.canSave)
    }
  }

  @Test
  fun `a fresh name clears the error and enables save`() = runTest {
    val vm = viewModel(FakeAccountRepository())
    vm.uiState.test {
      awaitItem() // initial, blank
      vm.onNameChange("HBL Savings")
      val state = awaitItem()
      assertNull(state.nameError)
      assertTrue(state.canSave)
    }
  }

  @Test
  fun `a name already in use is flagged taken`() = runTest {
    val vm = viewModel(FakeAccountRepository(listOf(account("Cash"))))
    vm.uiState.test {
      awaitItem() // initial, blank
      vm.onNameChange("Cash")
      assertEquals(NameError.Taken, awaitItem().nameError)
    }
  }

  @Test
  fun `saving a valid account creates it with the kind's icon and colour, then navigates back`() = runTest {
    val repo = FakeAccountRepository()
    val vm = viewModel(repo)
    vm.onNameChange("Cash")
    vm.onSelectType(AccountSubtype.CASH)
    // The opening balance is keyed in now, like every other amount in the app.
    vm.onKey(CalculatorKey.Digit(1))
    vm.onKey(CalculatorKey.Digit(2))
    vm.onKey(CalculatorKey.Decimal)
    vm.onKey(CalculatorKey.Digit(5))
    vm.onKey(CalculatorKey.Digit(0))

    vm.effects.test {
      vm.save()
      assertEquals(AddAccountEffect.NavigateBack, awaitItem())
    }

    val created = repo.snapshot().single()
    assertEquals("Cash", created.name)
    assertEquals("wallet", created.icon)
    assertEquals("cash", created.color)
    assertEquals(Money(1_250), created.openingBalance)
    assertEquals(AccountSubtype.CASH, created.subtype)
    assertTrue(created.inBudget)
    // Left on today, the opening balance is as of now.
    assertEquals(now, created.openingBalanceAt)
  }

  @Test
  fun `a savings account is created out of the budget`() = runTest {
    val repo = FakeAccountRepository()
    val vm = viewModel(repo)
    collect(vm)
    vm.onNameChange("HBL Savings")
    vm.onSelectType(AccountSubtype.SAVINGS)
    assertFalse(vm.uiState.value.inBudget)

    vm.effects.test {
      vm.save()
      assertEquals(AddAccountEffect.NavigateBack, awaitItem())
    }

    val created = repo.snapshot().single()
    assertEquals(AccountSubtype.SAVINGS, created.subtype)
    assertFalse(created.inBudget)
    assertEquals("savings", created.icon)
  }

  @Test
  fun `the budget switch overrides the type's default until the type changes`() = runTest {
    val vm = viewModel(FakeAccountRepository())
    collect(vm)
    vm.onSelectType(AccountSubtype.SAVINGS)
    vm.onInBudgetChange(true)
    assertTrue(vm.uiState.value.inBudget)
    // A new type brings its own default back.
    vm.onSelectType(AccountSubtype.SAVINGS)
    assertFalse(vm.uiState.value.inBudget)
    vm.onSelectType(AccountSubtype.CARD)
    assertTrue(vm.uiState.value.inBudget)
  }

  @Test
  fun `an earlier opening date is the start of that day, and a future one is today`() = runTest {
    val repo = FakeAccountRepository()
    val vm = viewModel(repo)
    collect(vm)
    vm.onNameChange("Bank")
    vm.onPickOpeningDate(LocalDate(2026, 12, 5))
    assertEquals(LocalDate(2026, 11, 30), vm.uiState.value.openingDate)

    vm.onPickOpeningDate(LocalDate(2026, 11, 1))
    vm.effects.test {
      vm.save()
      assertEquals(AddAccountEffect.NavigateBack, awaitItem())
    }
    // Midnight in Karachi (UTC+5) is 19:00 the day before in UTC.
    assertEquals(Instant.parse("2026-10-31T19:00:00Z"), repo.snapshot().single().openingBalanceAt)
  }

  @Test
  fun `saving a duplicate name reports a message instead of navigating`() = runTest {
    val vm = viewModel(FakeAccountRepository(listOf(account("Cash"))))
    vm.onNameChange("Cash")

    vm.effects.test {
      vm.save()
      assertTrue(awaitItem() is AddAccountEffect.ShowMessage)
    }
  }
}
