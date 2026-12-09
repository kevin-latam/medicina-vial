package lat.medicina.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lat.medicina.shared.data.repository.LocalDebtDataRepositoryImpl
import lat.medicina.shared.domain.usecase.CalculateDebtInvoiceUseCase
import lat.medicina.shared.presentation.DebtQuizViewModel
import lat.medicina.shared.presentation.QuizScreenStep
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class DebtQuizViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun fullQuizFlowProducesInvoiceAndResetsCleanly() = runTest(testDispatcher) {
        val viewModel = DebtQuizViewModel(
            repository = LocalDebtDataRepositoryImpl(),
            calculateDebtInvoiceUseCase = CalculateDebtInvoiceUseCase(random = Random(1)),
        )

        assertIs<QuizScreenStep.Intro>(viewModel.uiState.value.step)

        viewModel.startQuiz()
        assertEquals(QuizScreenStep.QuestionStep(0), viewModel.uiState.value.step)

        // Advance through steps 0 -> 4
        repeat(4) { viewModel.nextStep() }
        assertEquals(QuizScreenStep.QuestionStep(4), viewModel.uiState.value.step)

        // Select stealth option and submit
        val option = viewModel.uiState.value.stealthQuestion.options.first()
        viewModel.selectStealthOption(option)
        viewModel.nextStep()

        // Complete the three 700/700/600 ms calculation phases
        advanceTimeBy(700)
        runCurrent()
        advanceTimeBy(700)
        runCurrent()
        advanceTimeBy(600)
        runCurrent()
        assertIs<QuizScreenStep.Result>(viewModel.uiState.value.step)

        // Reset back to Intro
        viewModel.resetQuiz()
        assertIs<QuizScreenStep.Intro>(viewModel.uiState.value.step)

        viewModel.stopTicker()
    }
}

