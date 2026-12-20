package com.appointmentbot.profiles

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Domain profile aligned with the real site form field names (html name attributes).
 * [displayName] is local-only (list label); everything else maps 1:1 to form fields when possible.
 */
data class Profile(
    val id: String,
    val displayName: String,
    val category: String = "",
    // Personal
    val name: String = "",
    val surname: String = "",
    val fathersName: String = "",
    val grandfathersName: String = "",
    val mothersName: String = "",
    val dateOfBirth: String = "",
    val gender: String = "",
    val occupation: String = "",
    val religion: String = "",
    // Birth / location
    val country: String = "",
    val province: String = "",
    val city: String = "",
    // Residence
    val durationOfResidenceAbroad: String = "",
    val lastReturnDateToAfghanistan: String = "",
    val currentResidenced: String = "",
    // Family
    val numberOfChildren: String = "",
    val chNames: String = "",
    val maritalStatus: String = "",
    val motherTongue: String = "",
    val thumbprint: String = "",
    // Contact
    val phoneNumber: String = "",
    val emailAddress: String = "",
    val postAddress: String = "",
    // Registration place
    val team: String = "",
    val team2Detail: String = "",
    val team3Detail: String = "",
    val foreignDocumentNumber: String = "",
    val customFields: Map<String, String> = emptyMap(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val readable: Boolean = true,
) {
    override fun toString() =
        "Profile(id=$id, displayName=$displayName, category=$category, sensitive=<hidden>)"
}

data class ProfileDraft(
    val id: String? = null,
    val displayName: String = "",
    val category: String = "",
    val name: String = "",
    val surname: String = "",
    val fathersName: String = "",
    val grandfathersName: String = "",
    val mothersName: String = "",
    val dateOfBirth: String = "",
    val gender: String = "",
    val occupation: String = "",
    val religion: String = "",
    val country: String = "",
    val province: String = "",
    val city: String = "",
    val durationOfResidenceAbroad: String = "",
    val lastReturnDateToAfghanistan: String = "",
    val currentResidenced: String = "",
    val numberOfChildren: String = "",
    val chNames: String = "",
    val maritalStatus: String = "",
    val motherTongue: String = "",
    val thumbprint: String = "",
    val phoneNumber: String = "",
    val emailAddress: String = "",
    val postAddress: String = "",
    val team: String = "",
    val team2Detail: String = "",
    val team3Detail: String = "",
    val foreignDocumentNumber: String = "",
    val customFields: Map<String, String> = emptyMap(),
)

fun Profile.toDraft() = ProfileDraft(
    id = id,
    displayName = displayName,
    category = category,
    name = name,
    surname = surname,
    fathersName = fathersName,
    grandfathersName = grandfathersName,
    mothersName = mothersName,
    dateOfBirth = dateOfBirth,
    gender = gender,
    occupation = occupation,
    religion = religion,
    country = country,
    province = province,
    city = city,
    durationOfResidenceAbroad = durationOfResidenceAbroad,
    lastReturnDateToAfghanistan = lastReturnDateToAfghanistan,
    currentResidenced = currentResidenced,
    numberOfChildren = numberOfChildren,
    chNames = chNames,
    maritalStatus = maritalStatus,
    motherTongue = motherTongue,
    thumbprint = thumbprint,
    phoneNumber = phoneNumber,
    emailAddress = emailAddress,
    postAddress = postAddress,
    team = team,
    team2Detail = team2Detail,
    team3Detail = team3Detail,
    foreignDocumentNumber = foreignDocumentNumber,
    customFields = customFields,
)

sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult
    data class Invalid(val errors: List<String>) : SaveResult
}

/** Encrypted payload stored in ProfileEntity.sensitive */
@Serializable
data class SensitiveProfileData(
    val name: String = "",
    val surname: String = "",
    val fathersName: String = "",
    val grandfathersName: String = "",
    val mothersName: String = "",
    val dateOfBirth: String = "",
    val gender: String = "",
    val occupation: String = "",
    val religion: String = "",
    val country: String = "",
    val province: String = "",
    val city: String = "",
    val durationOfResidenceAbroad: String = "",
    val lastReturnDateToAfghanistan: String = "",
    val currentResidenced: String = "",
    val numberOfChildren: String = "",
    val chNames: String = "",
    val maritalStatus: String = "",
    val motherTongue: String = "",
    val thumbprint: String = "",
    val phoneNumber: String = "",
    val emailAddress: String = "",
    val postAddress: String = "",
    val team: String = "",
    val team2Detail: String = "",
    val team3Detail: String = "",
    val foreignDocumentNumber: String = "",
    // Legacy v1 fields kept for migration decode (ignore when empty)
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val postalCode: String = "",
    val notes: String = "",
)

// ── JSON interchange (version 2) ─────────────────────────────────────────────

@Serializable
data class ProfilesExport(
    val version: Int = 2,
    val siteId: String = SITE_ID_IVSF_GSIA,
    val profiles: List<ProfileJson> = emptyList(),
)

@Serializable
data class ProfileJson(
    val profileId: String = "",
    val displayName: String = "",
    val category: String = "",
    val name: String = "",
    val surname: String = "",
    @SerialName("fathers_name") val fathersName: String = "",
    @SerialName("grandfathers_name") val grandfathersName: String = "",
    @SerialName("mothers_name") val mothersName: String = "",
    @SerialName("date_of_birth") val dateOfBirth: String = "",
    val gender: String = "",
    val occupation: String = "",
    val religion: String = "",
    val country: String = "",
    val province: String = "",
    val city: String = "",
    @SerialName("duration_of_residence_abroad") val durationOfResidenceAbroad: String = "",
    @SerialName("last_return_date_to_afghanistan") val lastReturnDateToAfghanistan: String = "",
    @SerialName("current_residenced") val currentResidenced: String = "",
    @SerialName("Number_of_children") val numberOfChildren: String = "",
    @SerialName("Ch_names") val chNames: String = "",
    @SerialName("marital_status") val maritalStatus: String = "",
    @SerialName("mother_tongue") val motherTongue: String = "",
    val thumbprint: String = "",
    @SerialName("phone_number") val phoneNumber: String = "",
    @SerialName("email_address") val emailAddress: String = "",
    @SerialName("post_address") val postAddress: String = "",
    val team: String = "",
    @SerialName("team2_detail") val team2Detail: String = "",
    @SerialName("team3_detail") val team3Detail: String = "",
    @SerialName("foreign_document_number") val foreignDocumentNumber: String = "",
    val documents: Map<String, String?> = emptyMap(),
    val customFields: Map<String, String> = emptyMap(),
    // Legacy v1 keys (optional) for migration
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val postalCode: String = "",
    val notes: String = "",
)

fun Profile.toJson() = ProfileJson(
    profileId = id,
    displayName = displayName,
    category = category,
    name = name,
    surname = surname,
    fathersName = fathersName,
    grandfathersName = grandfathersName,
    mothersName = mothersName,
    dateOfBirth = dateOfBirth,
    gender = gender,
    occupation = occupation,
    religion = religion,
    country = country,
    province = province,
    city = city,
    durationOfResidenceAbroad = durationOfResidenceAbroad,
    lastReturnDateToAfghanistan = lastReturnDateToAfghanistan,
    currentResidenced = currentResidenced,
    numberOfChildren = numberOfChildren,
    chNames = chNames,
    maritalStatus = maritalStatus,
    motherTongue = motherTongue,
    thumbprint = thumbprint,
    phoneNumber = phoneNumber,
    emailAddress = emailAddress,
    postAddress = postAddress,
    team = team,
    team2Detail = team2Detail,
    team3Detail = team3Detail,
    foreignDocumentNumber = foreignDocumentNumber,
    customFields = customFields,
)

/** Map JSON (v1 or v2) into a draft, preferring v2 keys and falling back to v1. */
fun ProfileJson.toDraft(existingId: String? = null): ProfileDraft {
    val resolvedName = name.ifBlank { firstName }
    val resolvedSurname = surname.ifBlank { lastName }
    val resolvedFathers = fathersName.ifBlank { fatherName }
    val resolvedDob = dateOfBirth.ifBlank { birthDate }
    val resolvedPhone = phoneNumber.ifBlank { phone }
    val resolvedEmail = emailAddress.ifBlank { email }
    val resolvedAddress = postAddress.ifBlank { address }
    val label = displayName.ifBlank {
        listOf(resolvedName, resolvedSurname).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { profileId.ifBlank { "پروفایل" } }
    }
    return ProfileDraft(
        id = existingId ?: profileId.ifBlank { null },
        displayName = label,
        category = category,
        name = resolvedName,
        surname = resolvedSurname,
        fathersName = resolvedFathers,
        grandfathersName = grandfathersName,
        mothersName = mothersName,
        dateOfBirth = resolvedDob,
        gender = gender,
        occupation = occupation,
        religion = religion,
        country = country,
        province = province,
        city = city,
        durationOfResidenceAbroad = durationOfResidenceAbroad,
        lastReturnDateToAfghanistan = lastReturnDateToAfghanistan,
        currentResidenced = currentResidenced,
        numberOfChildren = numberOfChildren,
        chNames = chNames,
        maritalStatus = maritalStatus,
        motherTongue = motherTongue,
        thumbprint = thumbprint,
        phoneNumber = resolvedPhone,
        emailAddress = resolvedEmail,
        postAddress = resolvedAddress,
        team = team,
        team2Detail = team2Detail,
        team3Detail = team3Detail,
        foreignDocumentNumber = foreignDocumentNumber.ifBlank { passportNumber },
        customFields = customFields +
            listOfNotNull(
                nationalId.takeIf { it.isNotBlank() }?.let { "legacy_national_id" to it },
                postalCode.takeIf { it.isNotBlank() }?.let { "legacy_postal_code" to it },
                notes.takeIf { it.isNotBlank() }?.let { "legacy_notes" to it },
            ).toMap(),
    )
}

// ── Documents ────────────────────────────────────────────────────────────────

data class ProfileDocument(
    val id: String,
    val profileId: String,
    val type: String,
    val label: String,
    val uriOrPath: String,
    val mimeType: String,
    val createdAt: Long,
)

/** Standard document type matching the site upload field name. */
const val DOC_TAZKIRA = "document_tazkira"

// ── Site mapping ─────────────────────────────────────────────────────────────

const val SITE_ID_IVSF_GSIA = "ivsf_gsia"

data class SiteConfig(
    val siteId: String,
    val siteName: String,
    val baseUrl: String = "",
    val notes: String = "",
    val updatedAt: Long = 0,
    val fieldMappings: List<FieldMapping> = emptyList(),
)

data class FieldMapping(
    val id: String = "",
    val siteId: String = "",
    val profileField: String,
    val htmlName: String = "",
    val htmlId: String = "",
    val inputType: String = "text",
    val selector: String = "",
    val required: Boolean = false,
    val format: String = "",
    val validationRule: String = "",
)

@Serializable
data class SiteConfigExport(
    val version: Int = 1,
    val siteId: String,
    val siteName: String,
    val baseUrl: String = "",
    val notes: String = "",
    val fieldMappings: List<FieldMappingJson> = emptyList(),
)

@Serializable
data class FieldMappingJson(
    val profileField: String,
    val htmlName: String = "",
    val htmlId: String = "",
    val inputType: String = "text",
    val selector: String = "",
    val required: Boolean = false,
    val format: String = "",
    val validationRule: String = "",
)

/** Default mappings extracted from the real form HTML (editable in app settings). */
fun defaultIvsfGsiaMappings(siteId: String = SITE_ID_IVSF_GSIA): List<FieldMapping> = listOf(
    FieldMapping(siteId = siteId, profileField = "name", htmlName = "name", htmlId = "fullName", inputType = "text", required = true),
    FieldMapping(siteId = siteId, profileField = "surname", htmlName = "surname", htmlId = "surname", inputType = "text", required = true),
    FieldMapping(siteId = siteId, profileField = "fathersName", htmlName = "fathers_name", htmlId = "fatherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "grandfathersName", htmlName = "grandfathers_name", htmlId = "grandFatherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "mothersName", htmlName = "mothers_name", htmlId = "motherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "dateOfBirth", htmlName = "date_of_birth", htmlId = "birthDate", inputType = "date", required = true, format = "YYYY-MM-DD"),
    FieldMapping(siteId = siteId, profileField = "gender", htmlName = "gender", htmlId = "gender", inputType = "select", required = true),
    FieldMapping(siteId = siteId, profileField = "occupation", htmlName = "occupation", htmlId = "job", inputType = "select"),
    FieldMapping(siteId = siteId, profileField = "religion", htmlName = "religion", htmlId = "religion", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "country", htmlName = "country", htmlId = "country", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "province", htmlName = "province", htmlId = "province", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "city", htmlName = "city", htmlId = "city", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "durationOfResidenceAbroad", htmlName = "duration_of_residence_abroad", htmlId = "residenceDuration", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "lastReturnDateToAfghanistan", htmlName = "last_return_date_to_afghanistan", htmlId = "lastReturnDate", inputType = "date", format = "YYYY-MM-DD"),
    FieldMapping(siteId = siteId, profileField = "currentResidenced", htmlName = "current_residenced", htmlId = "currentResidence", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "numberOfChildren", htmlName = "Number_of_children", htmlId = "Number_of_children", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "chNames", htmlName = "Ch_names", htmlId = "Ch_names", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "maritalStatus", htmlName = "marital_status", htmlId = "maritalStatus", inputType = "select"),
    FieldMapping(siteId = siteId, profileField = "motherTongue", htmlName = "mother_tongue", htmlId = "motherTongue", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "thumbprint", htmlName = "thumbprint", htmlId = "signature", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "phoneNumber", htmlName = "phone_number", htmlId = "phone", inputType = "tel"),
    FieldMapping(siteId = siteId, profileField = "emailAddress", htmlName = "email_address", htmlId = "email_address", inputType = "email"),
    FieldMapping(siteId = siteId, profileField = "postAddress", htmlName = "post_address", htmlId = "post_address", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "team", htmlName = "team", htmlId = "appointmentPlace", inputType = "select", required = true),
    FieldMapping(siteId = siteId, profileField = "team2Detail", htmlName = "team2_detail", htmlId = "team2Detail", inputType = "select"),
    FieldMapping(siteId = siteId, profileField = "team3Detail", htmlName = "team3_detail", htmlId = "team3Detail", inputType = "select"),
    FieldMapping(siteId = siteId, profileField = "foreignDocumentNumber", htmlName = "foreign_document_number", htmlId = "foreignNumber", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "document_tazkira", htmlName = "document_tazkira", htmlId = "documentType", inputType = "file"),
)

// ── Import preview ───────────────────────────────────────────────────────────

data class ImportPreviewRow(
    val index: Int,
    val draft: ProfileDraft,
    val status: ImportRowStatus,
    val message: String = "",
    val existingId: String? = null,
)

enum class ImportRowStatus { OK, DUPLICATE, INVALID, EMPTY }

data class ImportPreview(
    val rows: List<ImportPreviewRow>,
    val version: Int = 2,
    val siteId: String = SITE_ID_IVSF_GSIA,
)

enum class DuplicatePolicy { SKIP, REPLACE, MERGE }

// ── Select option constants (UI) ─────────────────────────────────────────────

object ProfileOptions {
    val gender = listOf("Male", "Female")
    val occupation = listOf("self-employed", "skilledworker", "Unemployed", "other")
    val maritalStatus = listOf("Married", "Unmarried")
    /** team value → label */
    val teams = listOf("team2" to "زاهدان", "team3" to "مشهد")
}

/** Excel / CSV column headers matching JSON field names. */
val PROFILE_EXPORT_COLUMNS = listOf(
    "profile_id", "display_name", "name", "surname", "fathers_name", "grandfathers_name",
    "mothers_name", "date_of_birth", "gender", "occupation", "religion", "country",
    "province", "city", "duration_of_residence_abroad", "last_return_date_to_afghanistan",
    "current_residenced", "Number_of_children", "Ch_names", "marital_status", "mother_tongue",
    "thumbprint", "phone_number", "email_address", "post_address", "team", "team2_detail",
    "team3_detail", "foreign_document_number",
)
