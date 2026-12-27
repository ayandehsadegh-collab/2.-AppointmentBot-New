package com.appointmentbot.ivsf

import com.appointmentbot.profiles.Profile
import kotlinx.serialization.Serializable

/**
 * Exact JSON schema requested for IVSF batch input (array of objects).
 * Field names must not be renamed.
 */
@Serializable
data class JsonApplicant(
    val id: String,
    val fullName: String = "",
    val surname: String = "",
    val fatherName: String = "",
    val grandfatherName: String = "",
    val motherName: String = "",
    val birthJalali: String = "",
    val gender: String = "",
    val occupation: String = "",
    val religion: String = "",
    val country: String = "",
    val province: String = "",
    val city: String = "",
    val residenceDuration: String = "",
    val lastReturnDate: String = "",
    val currentResidence: String = "",
    val numberOfChildren: String = "",
    val familyNames: String = "",
    val maritalStatus: String = "",
    val motherTongue: String = "",
    val ethnicity: String = "",
    val email: String = "",
    val postAddress: String = "",
    val appointmentPlace: String = "",
    val documentDetail: String = "",
    val foreignDocumentNumber: String = "",
    val notes: String = "",
    val birthGregorian: String = "",
    val phone: String = "",
    val idDocument: String = "",
    val createdAt: String = "",
    val status: String = "pending",
    val pdf: String = "",
) {
    val displayName: String
        get() = listOf(fullName, surname).filter { it.isNotBlank() }.joinToString(" ").ifBlank { id }

    fun toProfile(): Profile {
        val team = when {
            appointmentPlace.equals("team3", true) -> "team3"
            appointmentPlace.equals("team2", true) -> "team2"
            appointmentPlace.equals("team1", true) -> "team1"
            appointmentPlace.isNotBlank() -> appointmentPlace
            else -> ""
        }
        val dob = birthGregorian.ifBlank { birthJalali }
        return Profile(
            id = id,
            displayName = displayName,
            name = fullName,
            surname = surname,
            fathersName = fatherName,
            grandfathersName = grandfatherName,
            mothersName = motherName,
            dateOfBirth = dob,
            gender = gender,
            occupation = occupation,
            religion = religion,
            country = country,
            province = province,
            city = city,
            durationOfResidenceAbroad = residenceDuration,
            lastReturnDateToAfghanistan = lastReturnDate,
            currentResidenced = currentResidence,
            numberOfChildren = numberOfChildren,
            chNames = familyNames,
            maritalStatus = maritalStatus,
            motherTongue = motherTongue,
            thumbprint = ethnicity,
            phoneNumber = phone,
            emailAddress = email,
            postAddress = postAddress,
            team = team,
            team2Detail = if (team == "team2") documentDetail else "",
            team3Detail = if (team == "team3") documentDetail else documentDetail,
            foreignDocumentNumber = foreignDocumentNumber,
            customFields = buildMap {
                if (notes.isNotBlank()) put("notes", notes)
                if (idDocument.isNotBlank()) put("idDocument", idDocument)
                if (pdf.isNotBlank()) put("pdf", pdf)
            },
        )
    }

    fun missingRequired(): List<String> {
        val miss = mutableListOf<String>()
        if (fullName.isBlank()) miss += "fullName"
        if (surname.isBlank()) miss += "surname"
        if (birthGregorian.isBlank() && birthJalali.isBlank()) miss += "birthGregorian/birthJalali"
        if (phone.isBlank()) miss += "phone"
        return miss
    }
}
