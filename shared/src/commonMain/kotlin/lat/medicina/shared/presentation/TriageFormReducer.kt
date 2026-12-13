package lat.medicina.shared.presentation

internal fun CertificateUiState.applyTriageEvent(event: TriageFormEvent): CertificateUiState =
    when (event) {
        is TriageFormEvent.FullNameChanged,
        is TriageFormEvent.CedulaPrefixSelected,
        is TriageFormEvent.CedulaDigitsChanged,
        is TriageFormEvent.BirthMonthSelected,
        is TriageFormEvent.BirthYearSelected,
        -> applyIdentityEvent(event)

        else -> applyLaterStepEvent(event)
    }

private fun CertificateUiState.applyIdentityEvent(event: TriageFormEvent): CertificateUiState =
    when (event) {
        is TriageFormEvent.FullNameChanged -> copy(fullNameInput = event.value, fullNameError = null)
        is TriageFormEvent.CedulaPrefixSelected -> copy(cedulaPrefix = event.prefix, cedulaError = null)
        is TriageFormEvent.CedulaDigitsChanged -> copy(cedulaDigitsInput = event.value, cedulaError = null)
        is TriageFormEvent.BirthMonthSelected -> copy(birthMonth = event.month)
        is TriageFormEvent.BirthYearSelected -> copy(birthYear = event.year)
        else -> this
    }

private fun CertificateUiState.applyLaterStepEvent(event: TriageFormEvent): CertificateUiState =
    when (event) {
        is TriageFormEvent.SexSelected -> copy(selectedSex = event.sex)
        is TriageFormEvent.BloodTypeSelected -> copy(bloodType = event.bloodType)
        is TriageFormEvent.UsesGlassesSelected -> copy(usesGlasses = event.usesGlasses)
        is TriageFormEvent.GradeSelected -> copy(certificateGrade = event.grade)
        is TriageFormEvent.ColorVisionReadingChanged -> copy(
            colorVisionReadings = colorVisionReadings + (event.plateId to event.reading),
        )
        is TriageFormEvent.AcuityReadingChanged -> copy(
            acuityReadings = acuityReadings + (event.lineId to event.reading),
        )
        is TriageFormEvent.AstigmatismAnswerSelected -> copy(astigmatismAnswer = event.answer)
        is TriageFormEvent.PaymentReferenceChanged -> copy(
            paymentReference = event.value,
            paymentReferenceError = null,
        )
        is TriageFormEvent.PaymentMethodSelected -> copy(paymentMethod = event.method)
        else -> this
    }
