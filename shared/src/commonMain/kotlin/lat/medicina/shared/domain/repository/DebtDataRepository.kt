package lat.medicina.shared.domain.repository

import kotlinx.coroutines.flow.Flow
import lat.medicina.shared.domain.model.CountryDebtProfile
import lat.medicina.shared.domain.model.QuizActivity
import lat.medicina.shared.domain.model.StealthQuestion

interface DebtDataRepository {
    fun getCountries(): List<CountryDebtProfile>
    fun getRandomStealthQuestion(): StealthQuestion
    fun getRecentQuizActivities(): List<QuizActivity>
    fun observeQuizActivities(): Flow<QuizActivity>
}
