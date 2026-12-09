package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.ChildrenBracket
import lat.medicina.shared.domain.model.CountryDebtProfile
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.domain.model.QuizActivity
import lat.medicina.shared.domain.model.QuizSubmission
import lat.medicina.shared.domain.model.StealthOption
import lat.medicina.shared.domain.model.WorkSector
import lat.medicina.shared.domain.repository.DebtDataRepository
import lat.medicina.shared.domain.usecase.CalculateDebtInvoiceUseCase

class DebtQuizViewModel(
    private val repository: DebtDataRepository,
    private val calculateDebtInvoiceUseCase: CalculateDebtInvoiceUseCase,
) : ViewModel() {
    private var calculationJob: Job? = null

    private val countries = repository.getCountries()
    private val initialCountry = countries.first()
    private val initialStealthQuestion = repository.getRandomStealthQuestion()

    private val recentQuizActivities = repository.getRecentQuizActivities()
    private val tickerBufferSize = 50
    private var tickerJob: Job? = null

    private fun initialTickerActivities(): List<QuizActivity> =
        recentQuizActivities.shuffled().take(tickerBufferSize)

    private val _uiState = MutableStateFlow(
        DebtQuizUiState(
            step = QuizScreenStep.Intro,
            availableCountries = countries,
            selectedCountry = initialCountry,
            stealthQuestion = initialStealthQuestion,
            recentQuizActivities = recentQuizActivities,
            tickerActivities = initialTickerActivities()
        )
    )
    val uiState: StateFlow<DebtQuizUiState> = _uiState.asStateFlow()

    init {
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            repository.observeQuizActivities().collect { activity ->
                val currentBuffer = _uiState.value.tickerActivities
                val updatedBuffer = (currentBuffer + activity).takeLast(tickerBufferSize)
                _uiState.update { it.copy(tickerActivities = updatedBuffer) }
            }
        }
    }

    fun startQuiz() {
        calculationJob?.cancel()
        _uiState.update {
            it.copy(
                step = QuizScreenStep.QuestionStep(0),
                stealthQuestion = repository.getRandomStealthQuestion(),
                selectedStealthOption = null
            )
        }
    }

    fun selectCountry(country: CountryDebtProfile) {
        _uiState.update { it.copy(selectedCountry = country) }
    }

    fun updateBirthYear(year: Int) {
        _uiState.update { it.copy(birthYear = year.coerceIn(1930, 2025)) }
    }

    fun selectChildren(bracket: ChildrenBracket) {
        _uiState.update { it.copy(selectedChildren = bracket) }
    }

    fun selectSector(sector: WorkSector) {
        _uiState.update { it.copy(selectedSector = sector) }
    }

    fun selectStealthOption(option: StealthOption) {
        _uiState.update { it.copy(selectedStealthOption = option) }
    }

    fun nextStep() {
        val currentStep = _uiState.value.step
        if (currentStep is QuizScreenStep.QuestionStep) {
            if (currentStep.stepIndex < LAST_STEP_INDEX) {
                _uiState.update { it.copy(step = QuizScreenStep.QuestionStep(currentStep.stepIndex + 1)) }
            } else {
                submitQuiz()
            }
        }
    }

    fun previousStep() {
        val currentStep = _uiState.value.step
        if (currentStep is QuizScreenStep.QuestionStep) {
            if (currentStep.stepIndex > 0) {
                _uiState.update { it.copy(step = QuizScreenStep.QuestionStep(currentStep.stepIndex - 1)) }
            } else {
                _uiState.update { it.copy(step = QuizScreenStep.Intro) }
            }
        }
    }

    private fun submitQuiz() {
        val state = _uiState.value
        val stealthOption = state.selectedStealthOption ?: state.stealthQuestion.options.last()

        val submission = QuizSubmission(
            country = state.selectedCountry,
            birthYear = state.birthYear,
            childrenBracket = state.selectedChildren,
            workSector = state.selectedSector,
            selectedStealthOption = stealthOption
        )

        calculationJob?.cancel()
        calculationJob = viewModelScope.launch {
            _uiState.update { it.copy(step = QuizScreenStep.Calculating("Consultando reservas del Banco Central...")) }
            delay(700)
            _uiState.update { it.copy(step = QuizScreenStep.Calculating("Calculando intereses moratorios acumulados...")) }
            delay(700)
            _uiState.update { it.copy(step = QuizScreenStep.Calculating("Emitiendo factura oficial inapelable...")) }
            delay(600)

            val invoice = calculateDebtInvoiceUseCase(submission)
            _uiState.update { it.copy(step = QuizScreenStep.Result(invoice)) }
        }
    }

    fun openSavedInvoice(invoice: DebtInvoice) {
        calculationJob?.cancel()
        _uiState.update { it.copy(step = QuizScreenStep.Result(invoice)) }
    }

    fun resetQuiz() {
        calculationJob?.cancel()
        _uiState.update {
            it.copy(
                step = QuizScreenStep.Intro,
                selectedCountry = initialCountry,
                birthYear = 1995,
                selectedChildren = ChildrenBracket.NONE,
                selectedSector = WorkSector.PRIVATE_TECH,
                stealthQuestion = repository.getRandomStealthQuestion(),
                selectedStealthOption = null
            )
        }
    }

    internal fun stopTicker() {
        tickerJob?.cancel()
    }

    companion object {
        const val TOTAL_STEPS = 5
        private const val LAST_STEP_INDEX = TOTAL_STEPS - 1
    }
}
