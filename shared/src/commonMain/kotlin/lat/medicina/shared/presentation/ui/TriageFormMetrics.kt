package lat.medicina.shared.presentation.ui

/**
 * The one measure every part of the triage questionnaire is laid out against.
 *
 * The step counter, the progress bar, the form card and the footer buttons all read these values
 * instead of carrying their own copies, so the four elements cannot drift apart: changing a value
 * here moves all of them together. Without a single source the footer buttons in particular tend
 * to end up a few dp wider than the card above them, which reads as a broken layout.
 */
internal object TriageFormMetrics {
    /** Width the form is allowed to grow to on a wide screen. */
    const val MAX_FORM_WIDTH_DP = 560

    /** Below this viewport width the form switches to its compact horizontal padding. */
    const val MOBILE_BREAKPOINT_DP = 600

    /** Horizontal padding around the form on a narrow (phone) viewport. */
    const val COMPACT_HORIZONTAL_PADDING_DP = 8

    /** Horizontal padding around the form on a wide viewport. */
    const val WIDE_HORIZONTAL_PADDING_DP = 32

    /** Padding inside the form card. */
    const val CARD_PADDING_DP = 20

    /** Padding between the four sections of the grid (indicator, card, footer bar). */
    const val SECTION_SPACING_DP = 10

    /** Corner radius of the form card. */
    const val CARD_CORNER_DP = 16

    /** Border width of the form card. */
    const val CARD_BORDER_DP = 2

    /** Height of the footer buttons, so both share one baseline. */
    const val BUTTON_HEIGHT_DP = 48
}
