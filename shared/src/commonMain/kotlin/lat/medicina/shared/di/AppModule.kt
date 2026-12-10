package lat.medicina.shared.di

import lat.medicina.shared.data.cache.createPlatformCertificateCache
import lat.medicina.shared.data.repository.InMemoryEvaluationRecordRepository
import lat.medicina.shared.data.repository.InMemoryHandoffRepository
import lat.medicina.shared.data.repository.InMemorySessionStateRepository
import lat.medicina.shared.data.repository.LocalDebtDataRepositoryImpl
import lat.medicina.shared.data.repository.MockCertificateRepository
import lat.medicina.shared.data.repository.SupabaseAuthRepository
import lat.medicina.shared.data.repository.SupabaseCertificateRepository
import lat.medicina.shared.data.repository.SupabaseInvoiceRepository
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.repository.CertificateCache
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.domain.repository.DebtDataRepository
import lat.medicina.shared.domain.repository.EvaluationRecordRepository
import lat.medicina.shared.domain.repository.HandoffRepository
import lat.medicina.shared.domain.repository.InvoiceRepository
import lat.medicina.shared.domain.repository.SessionStateRepository
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.service.SystemDateTimeProvider
import lat.medicina.shared.domain.usecase.CalculateDebtInvoiceUseCase
import lat.medicina.shared.domain.usecase.ConsolidateHandoffsUseCase
import lat.medicina.shared.domain.usecase.DetectContextDriftUseCase
import lat.medicina.shared.domain.usecase.DetectOwnershipConflictsUseCase
import lat.medicina.shared.domain.usecase.DiagnoseRootCauseUseCase
import lat.medicina.shared.domain.usecase.EvaluatePreToolUseUseCase
import lat.medicina.shared.domain.usecase.EvaluateRunUseCase
import lat.medicina.shared.domain.usecase.ExtractGitPushUseCase
import lat.medicina.shared.domain.usecase.LoadCertificateUseCase
import lat.medicina.shared.domain.usecase.PlanOrchestrationUseCase
import lat.medicina.shared.domain.usecase.ProcessPaymentIntentUseCase
import lat.medicina.shared.domain.usecase.RecordEvaluationUseCase
import lat.medicina.shared.domain.usecase.RecordSessionCheckpointUseCase
import lat.medicina.shared.domain.usecase.ReleaseCertificateUseCase
import lat.medicina.shared.domain.usecase.RequestHomeExamDeliveryUseCase
import lat.medicina.shared.domain.usecase.SelectGuardrailControlUseCase
import lat.medicina.shared.domain.usecase.SubmitTriageAndReserveUseCase
import lat.medicina.shared.domain.usecase.ValidateTriageRulesUseCase
import lat.medicina.shared.domain.usecase.VerifyCertificatePassUseCase
import lat.medicina.shared.domain.usecase.rules.MustHaveAgeRule
import lat.medicina.shared.domain.usecase.rules.TriageRule
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.CertificateViewModel
import lat.medicina.shared.presentation.DebtQuizViewModel
import lat.medicina.shared.presentation.InvoiceReceiptViewModel
import lat.medicina.shared.presentation.VerifyCertificateViewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val appModule = module {
    // Data Layer
    single<DebtDataRepository> { LocalDebtDataRepositoryImpl() }
    // GH-600 Domain 3: durable, resumable session state
    single<SessionStateRepository> { InMemorySessionStateRepository() }
    // GH-600 Domain 4: durable evaluation evidence
    single<EvaluationRecordRepository> { InMemoryEvaluationRecordRepository() }
    // GH-600 Domain 5: multi-agent handoff persistence
    single<HandoffRepository> { InMemoryHandoffRepository() }

    // Auth Config
    single<AuthConfig> {
        AuthConfig(
            supabaseUrl = getProperty(
                "SUPABASE_URL",
                "https://wmntfmblhajxjaopniyz.supabase.co"
            ),
            publishableKey = getProperty(
                "SUPABASE_PUBLISHABLE_KEY",
                "sb_publishable_8sys7TstpLWdZ0rBV4-wTA_HlnKudWe"
            )
        )
    }

    // AuthRepository with Supabase implementation
    single<AuthRepository> {
        SupabaseAuthRepository(
            client = get(),
            config = get()
        )
    }

    single<InvoiceRepository> {
        SupabaseInvoiceRepository(
            client = get(),
            config = get()
        )
    }

    // Digital Temporary Certificate & Triage Layer
    single<DateTimeProvider> { SystemDateTimeProvider() }
    single<CertificateCache> { createPlatformCertificateCache() }
    single<CertificateRepository> {
        val useSupabase = getProperty("USE_SUPABASE_CERTIFICATES", "true") == "true"
        if (useSupabase) {
            SupabaseCertificateRepository(client = get(), config = get())
        } else {
            MockCertificateRepository(dateTimeProvider = get())
        }
    }
    single<List<TriageRule>> { listOf(MustHaveAgeRule) }

    // Domain Layer
    factory { CalculateDebtInvoiceUseCase() }
    factory { ValidateTriageRulesUseCase(rules = get(), dateTimeProvider = get()) }
    factory { SubmitTriageAndReserveUseCase(validateTriageRules = get(), repository = get()) }
    factory { ProcessPaymentIntentUseCase(repository = get(), cache = get()) }
    factory { ReleaseCertificateUseCase(repository = get()) }
    factory { RequestHomeExamDeliveryUseCase(repository = get()) }
    factory { LoadCertificateUseCase(repository = get(), cache = get()) }
    factory { VerifyCertificatePassUseCase(repository = get()) }
    factory { RecordSessionCheckpointUseCase(repository = get()) }
    factory { DetectContextDriftUseCase() }

    // GH-600 Domain 4: evaluation, error analysis, and tuning
    factory { DiagnoseRootCauseUseCase() }
    factory { EvaluateRunUseCase(diagnoseRootCause = get()) }
    factory { RecordEvaluationUseCase(repository = get(), evaluateRun = get()) }

    // GH-600 Domain 5: multi-agent coordination
    factory { DetectOwnershipConflictsUseCase() }
    factory { PlanOrchestrationUseCase() }
    factory { ConsolidateHandoffsUseCase() }

    // GH-600 Domain 6: guardrails and accountability
    factory { ExtractGitPushUseCase() }
    factory { EvaluatePreToolUseUseCase(extractGitPush = get()) }
    factory { SelectGuardrailControlUseCase() }

    // Presentation Layer (lifecycle-scoped via koin-compose-viewmodel)
    viewModelOf(::DebtQuizViewModel)
    viewModelOf(::AuthViewModel)
    viewModelOf(::InvoiceReceiptViewModel)
    viewModelOf(::CertificateViewModel)
    viewModelOf(::VerifyCertificateViewModel)
}
