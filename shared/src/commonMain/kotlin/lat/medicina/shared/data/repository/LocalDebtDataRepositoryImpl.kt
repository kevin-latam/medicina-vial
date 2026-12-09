package lat.medicina.shared.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import lat.medicina.shared.data.dummy.DummyQuizActivityData
import lat.medicina.shared.data.dummy.StealthQuestionBank
import lat.medicina.shared.domain.model.CountryDebtProfile
import lat.medicina.shared.domain.model.QuizActivity
import lat.medicina.shared.domain.model.StealthQuestion
import lat.medicina.shared.domain.repository.DebtDataRepository

class LocalDebtDataRepositoryImpl : DebtDataRepository {

    private val countries = listOf(
        CountryDebtProfile(
            code = "VE",
            nameEs = "Venezuela",
            flagEmoji = "🇻🇪",
            totalDebtUsd = 237_544_000_000.0, // $237.544 billion
            totalPopulation = 28_500_000L,    // 28.5 million -> $8,334.88 base/person
            activeTaxpayerRatio = 0.42,
            dataSourceNoteEs = "Deuda Externa Total Consolidada",
            lastUpdatedYear = 2026
        ),
        CountryDebtProfile(
            code = "AR",
            nameEs = "Argentina",
            flagEmoji = "🇦🇷",
            totalDebtUsd = 460_000_000_000.0,
            totalPopulation = 46_700_000L,
            activeTaxpayerRatio = 0.48,
            dataSourceNoteEs = "Deuda Pública Bruta Nacional",
            lastUpdatedYear = 2026
        ),
        CountryDebtProfile(
            code = "US",
            nameEs = "Estados Unidos",
            flagEmoji = "🇺🇸",
            totalDebtUsd = 35_400_000_000_000.0,
            totalPopulation = 340_000_000L,
            activeTaxpayerRatio = 0.50,
            dataSourceNoteEs = "Deuda Pública Federal Total",
            lastUpdatedYear = 2026
        ),
        CountryDebtProfile(
            code = "ES",
            nameEs = "España",
            flagEmoji = "🇪🇸",
            totalDebtUsd = 1_650_000_000_000.0,
            totalPopulation = 48_600_000L,
            activeTaxpayerRatio = 0.46,
            dataSourceNoteEs = "Deuda Pública según Protocolo PDE",
            lastUpdatedYear = 2026
        )
    )

    private val stealthQuestions = StealthQuestionBank.questions

    override fun getCountries(): List<CountryDebtProfile> = countries

    override fun getRandomStealthQuestion(): StealthQuestion = stealthQuestions.random()

    // Método para obtener las actividades de cuestionario más recientes
    override fun getRecentQuizActivities(): List<QuizActivity> =
        DummyQuizActivityData.recentActivities(count = 500)

    override fun observeQuizActivities(): Flow<QuizActivity> = flow {
        emit(DummyQuizActivityData.randomActivity())
        while (currentCoroutineContext().isActive) {
            delay(6500)
            emit(DummyQuizActivityData.randomActivity())
        }
    }
}
