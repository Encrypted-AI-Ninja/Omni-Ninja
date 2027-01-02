package com.example.claims

/**
 * The usual steps of a claim, so that nobody has to begin with an empty page. They only hold what is true in general. What counts is
 * always the letter and the policy, and the texts say so.
 */
enum class ClaimTemplate(val label: String, val about: String, internal val office: String, private val make: () -> List<Step>) {
    ShortTerm("SHORT-TERM DISABILITY", "With an insurer, for the first weeks or months.", "", {
        listOf(
            step("Ask for the claim forms", "From the insurer, or from the people who pay your wages. Ask for everything in one envelope or email."),
            step("Read until when they want them", "It stands in the policy or on the form. Write the day down here as a deadline."),
            step("Fill in your part"),
            step("Get the doctor's part", "Ask the office when it will be ready, and who sends it."),
            step("Get the employer's part", "Only if the insurance comes from your job."),
            step("Send it all and keep a copy", "Keep the receipt, too. It proves the day."),
            step("Write down the claim number", "And the name of the person who handles it."),
            step("Ask whether anything is missing", "A call about a week later saves many weeks."),
            step("The decision came", "Read the whole letter, more than once.", key = "letter"),
            step("Approved: check the first payment", "Is the amount right, and until when does it run?"),
            step("Denied: find out how to appeal", "The letter has to say how, and until when. Write that day down here as a deadline."),
        )
    }),
    LongTerm("LONG-TERM DISABILITY", "With an insurer, for when the short-term money ends.", "", {
        listOf(
            step("Ask when short-term money ends", "And how long before that day they want the long-term claim."),
            step("Ask for the long-term forms"),
            step("Fill in your part", "Say what you can't do any more on an ordinary day, with examples."),
            step("Get the doctor's part", "With the newest records and test results."),
            step("Send it all and keep a copy", "Keep the receipt, too. It proves the day."),
            step("Write down the claim number", "And the name of the person who handles it."),
            step("Ask about Social Security", "Many insurers want you to apply there, too, and count that money in. Ask what your policy says."),
            step("Ask whether anything is missing", "A call about two weeks later saves many weeks."),
            step("The decision came", "Read the whole letter, more than once.", key = "letter"),
            step("Approved: check the first payment", "Is the amount right? Ask what they will want to see from you later, and when."),
            step("Denied: find out how to appeal", "The letter has to say how, and until when. Write that day down here as a deadline."),
        )
    }),

    // The ways to apply and the medical release: ssa.gov/applyfordisability and ssa.gov/pubs/EN-05-10550.pdf. The exam: 20 CFR 404.1518.
    SocialSecurity("SOCIAL SECURITY DISABILITY", "The first application, online, by phone or in an office.", "Social Security", {
        listOf(
            step("Collect what they ask for", "Doctors with addresses, medicines, test dates, and the jobs you had."),
            step("Apply", "Online at ssa.gov, by phone at 1-800-772-1213, or in an office."),
            step("Fill in the disability report", "About your health, your work and your days."),
            step("Sign the medical release", "Form SSA-827. With it, they may ask your doctors."),
            step("Write down the confirmation number", "With it you can look up how far they are at ssa.gov."),
            step("Answer every letter from them", "Each has a day in it. Write it down here as a deadline."),
            step("Go to every exam they set up", "If you can't, call them before that day."),
            step("The decision came", "Tick this when the letter is here. If it is a no, I work out the last day for an appeal with you.", key = "letter"),
            step("Denied: send the appeal", APPEAL, after = "letter", within = SSA_APPEAL_DAYS),
        )
    }),

    // The four levels of appeal, their time limits and forms: ssa.gov/pubs/EN-05-10058.pdf and ssa.gov/forms/ha-501.html.
    Appeal("SOCIAL SECURITY APPEAL", "After a no. There are four levels, one after another.", "Social Security", {
        listOf(
            step("The letter with the no came", "Tick this when it is here. Then I work out the last day for the appeal with you.", key = "letter"),
            step("Read why they said no", "The letter names the papers they looked at. What is missing?"),
            step("Think about help", "A lawyer or an advocate may speak for you. Ask what it costs before you sign."),
            step("Level 1: ask for a reconsideration", "$APPEAL The form is SSA-561.", after = "letter", within = SSA_APPEAL_DAYS),
            step("Send what is new", "New doctors, new tests, and what has become worse."),
            step("Keep the proof that you sent it", "The confirmation number, or the receipt from the post office."),
            step("The second decision came", "Tick this when the letter is here.", key = "second"),
            step("Level 2: ask for a hearing with a judge", "$APPEAL The form is HA-501.", after = "second", within = SSA_APPEAL_DAYS),
            step("The judge's decision came", "Tick this when the letter is here.", key = "third"),
            step("Level 3: ask the Appeals Council", APPEAL, after = "third", within = SSA_APPEAL_DAYS),
            step("The Council's answer came", "Tick this when the letter is here.", key = "fourth"),
            step("Level 4: go to a federal court", "$APPEAL For this one, talk to a lawyer.", after = "fourth", within = SSA_APPEAL_DAYS),
        )
    }),
    Empty("WITHOUT STEPS", "You write down your own.", "", { emptyList() }),
    ;

    fun claim(name: String, today: Day): Claim = Claim(Claim.newId(), name, office, steps = make()).happened(today, "Claim begun")

    companion object {
        /**
         * "Generally, you have 60 days from the date you receive the notice of our decision to ask for any appeal. We assume you will get
         * our notice within 5 days after the date on the letter." From ssa.gov/pubs/EN-05-10058.pdf and
         * ssa.gov/apply/appeal-decision-we-made/request-reconsideration, found through a search of ssa.gov on January 1, 2027. The rule
         * itself stands in 20 CFR 404.909 (the 60 days) and 404.901 (the 5 days), read on the same day.
         */
        const val SSA_APPEAL_DAYS = 60

        internal const val APPEAL = "You normally have 60 days from the day the letter reached you. They assume it took 5 days at most. The letter itself counts, so go by what it says."

        /**
         * The last day for an appeal, counted from the date that is printed on the letter and not from the day it came. That is never too
         * late: they count from five days after that date unless the user can show that the letter took longer.
         */
        fun lastDay(onLetter: Day, within: Int): Day = onLetter + within

        /** Says where that day comes from, and what really counts. */
        internal fun because(within: Int) =
            "Social Security normally gives you $within days to appeal. They count from the day the letter reached you, and assume that it took 5 days at most. " +
                "I count from the date on the letter itself, so that you are on the safe side. If your letter names a day, that one counts."

        /** When to remind of an appeal, in days before. There is a lot to do for it. */
        private const val EARLY = 14

        private fun step(name: String, about: String? = null, key: String? = null, after: String? = null, within: Int = 0) =
            Step(Step.newId(), name, about = about, daysBefore = if (after == null) 7 else EARLY, key = key, after = after, within = within)
    }
}
