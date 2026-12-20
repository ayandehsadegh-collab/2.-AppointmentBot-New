package com.appointmentbot.profiles

import kotlinx.serialization.Serializable

/** Domain model returned to UI. Sensitive values are decrypted when readable. */
data class Profile(
    val id: String,
    val displayName: String,
    val category: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val idNumber: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val passportIssueDate: String = "",
    val passportExpiryDate: String = "",
    val birthCountry: String = "",
    val issuingCountry: String = "",
    val gender: String = "",
    val maritalStatus: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val country: String = "",
    val postalCode: String = "",
    val notes: String = "",
    val customFields: Map<String, String> = emptyMap(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val readable: Boolean = true,
) {
    override fun toString() =
        "Profile(id=$id, displayName=$displayName, category=$category, sensitive=<hidden>)"
}

/** Input for create / edit. [id] == null creates a new profile. */
data class ProfileDraft(
    val id: String? = null,
    val displayName: String = "",
    val category: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val idNumber: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val passportIssueDate: String = "",
    val passportExpiryDate: String = "",
    val birthCountry: String = "",
    val issuingCountry: String = "",
    val gender: String = "",
    val maritalStatus: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val country: String = "",
    val postalCode: String = "",
    val notes: String = "",
    val customFields: Map<String, String> = emptyMap(),
)

fun Profile.toDraft() = ProfileDraft(
    id = id,
    displayName = displayName,
    category = category,
    firstName = firstName,
    lastName = lastName,
    fatherName = fatherName,
    birthDate = birthDate,
    idNumber = idNumber,
    nationalId = nationalId,
    passportNumber = passportNumber,
    passportIssueDate = passportIssueDate,
    passportExpiryDate = passportExpiryDate,
    birthCountry = birthCountry,
    issuingCountry = issuingCountry,
    gender = gender,
    maritalStatus = maritalStatus,
    phone = phone,
    email = email,
    address = address,
    city = city,
    country = country,
    postalCode = postalCode,
    notes = notes,
    customFields = customFields,
)

sealed interface SaveResult {
    data class Saved(val id: String) : SaveResult
    data class Invalid(val errors: List<String>) : SaveResult
}

@Serializable
data class SensitiveProfileData(
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val idNumber: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val passportIssueDate: String = "",
    val passportExpiryDate: String = "",
    val birthCountry: String = "",
    val issuingCountry: String = "",
    val gender: String = "",
    val maritalStatus: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val country: String = "",
    val postalCode: String = "",
    val notes: String = "",
)

// ── JSON interchange ─────────────────────────────────────────────────────────

@Serializable
data class ProfilesExport(
    val version: Int = 1,
    val profiles: List<ProfileJson> = emptyList(),
)

@Serializable
data class ProfileJson(
    val profileId: String = "",
    val displayName: String = "",
    val category: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val idNumber: String = "",
    val nationalId: String = "",
    val passportNumber: String = "",
    val passportIssueDate: String = "",
    val passportExpiryDate: String = "",
    val birthCountry: String = "",
    val issuingCountry: String = "",
    val gender: String = "",
    val maritalStatus: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val country: String = "",
    val postalCode: String = "",
    val notes: String = "",
    val customFields: Map<String, String> = emptyMap(),
)

fun Profile.toJson() = ProfileJson(
    profileId = id,
    displayName = displayName,
    category = category,
    firstName = firstName,
    lastName = lastName,
    fatherName = fatherName,
    birthDate = birthDate,
    idNumber = idNumber,
    nationalId = nationalId,
    passportNumber = passportNumber,
    passportIssueDate = passportIssueDate,
    passportExpiryDate = passportExpiryDate,
    birthCountry = birthCountry,
    issuingCountry = issuingCountry,
    gender = gender,
    maritalStatus = maritalStatus,
    phone = phone,
    email = email,
    address = address,
    city = city,
    country = country,
    postalCode = postalCode,
    notes = notes,
    customFields = customFields,
)

fun ProfileJson.toDraft(existingId: String? = null) = ProfileDraft(
    id = existingId ?: profileId.ifBlank { null },
    displayName = displayName.ifBlank { listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { profileId } },
    category = category,
    firstName = firstName,
    lastName = lastName,
    fatherName = fatherName,
    birthDate = birthDate,
    idNumber = idNumber,
    nationalId = nationalId,
    passportNumber = passportNumber,
    passportIssueDate = passportIssueDate,
    passportExpiryDate = passportExpiryDate,
    birthCountry = birthCountry,
    issuingCountry = issuingCountry,
    gender = gender,
    maritalStatus = maritalStatus,
    phone = phone,
    email = email,
    address = address,
    city = city,
    country = country,
    postalCode = postalCode,
    notes = notes,
    customFields = customFields,
)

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

// ── Site mapping ─────────────────────────────────────────────────────────────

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
    val version: Int = 1,
)

enum class DuplicatePolicy { SKIP, REPLACE, MERGE }
