package lat.medicina.shared.presentation

import lat.medicina.shared.domain.model.ChildrenBracket
import lat.medicina.shared.domain.model.CountryDebtProfile
import lat.medicina.shared.domain.model.DebtInvoice
import lat.medicina.shared.domain.model.QuizActivity
import lat.medicina.shared.domain.model.StealthOption
import lat.medicina.shared.domain.model.StealthQuestion
import lat.medicina.shared.domain.model.WorkSector

sealed interface QuizScreenStep {
    data object Intro : QuizScreenStep
    data class QuestionStep(val stepIndex: Int) : QuizScreenStep // 0..4
    data class Calculating(val statusMessageEs: String) : QuizScreenStep
    data class Result(val invoice: DebtInvoice) : QuizScreenStep
}

data class DebtQuizUiState(
    val step: QuizScreenStep = QuizScreenStep.Intro,
    val availableCountries: List<CountryDebtProfile> = emptyList(),
    val selectedCountry: CountryDebtProfile,
    val birthYear: Int = 1995,
    val selectedChildren: ChildrenBracket = ChildrenBracket.NONE,
    val selectedSector: WorkSector = WorkSector.PRIVATE_TECH,
    val stealthQuestion: StealthQuestion,
    val selectedStealthOption: StealthOption? = null,
    val recentQuizActivities: List<QuizActivity> = emptyList(),
    val tickerActivities: List<QuizActivity> = emptyList()
)
