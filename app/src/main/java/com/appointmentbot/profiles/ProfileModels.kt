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
    val customFields: Map<String, String> = emptyMap(),
    // legacy aliases for migration
    val firstName: String = "",
    val lastName: String = "",
    val fatherName: String = "",
    val birthDate: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
)

@Serializable
data class ProfileJsonV2(
    val version: Int = 2,
    val profiles: List<ProfileJsonItem> = emptyList(),
)

@Serializable
data class ProfileJsonItem(
    val id: String = "",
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
    val customFields: Map<String, String> = emptyMap(),
)

data class ProfileDocument(
    val id: String,
    val profileId: String,
    val type: String,
    val uriOrPath: String,
    val displayName: String = "",
    val mimeType: String = "",
    val createdAt: Long = 0,
)

data class SiteConfig(
    val siteId: String = SITE_ID_IVSF_GSIA,
    val displayName: String = "IVSF GSIA",
    val baseUrl: String = "https://ivsf.gsia.gov.af",
    val formPath: String = "/appointment_form",
    val fieldMappings: List<FieldMapping> = emptyList(),
)

data class FieldMapping(
    val siteId: String = SITE_ID_IVSF_GSIA,
    val profileField: String = "",
    val htmlName: String = "",
    val htmlId: String = "",
    val inputType: String = "text",
    val required: Boolean = false,
    val format: String = "",
)

@Serializable
data class FieldMappingJson(
    val profileField: String = "",
    val htmlName: String = "",
    val htmlId: String = "",
    val inputType: String = "text",
    val required: Boolean = false,
    val format: String = "",
)

const val SITE_ID_IVSF_GSIA = "ivsf_gsia"
const val DOC_TAZKIRA = "tazkira"

fun defaultIvsfGsiaMappings(siteId: String = SITE_ID_IVSF_GSIA): List<FieldMapping> = listOf(
    FieldMapping(siteId = siteId, profileField = "name", htmlName = "name", htmlId = "fullName", inputType = "text", required = true),
    FieldMapping(siteId = siteId, profileField = "surname", htmlName = "surname", htmlId = "surname", inputType = "text", required = true),
    FieldMapping(siteId = siteId, profileField = "fathersName", htmlName = "fathers_name", htmlId = "fatherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "grandfathersName", htmlName = "grandfathers_name", htmlId = "grandFatherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "mothersName", htmlName = "mothers_name", htmlId = "motherName", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "dateOfBirth", htmlName = "date_of_birth", htmlId = "birthDate", inputType = "date", required = true, format = "yy/mm/dd"),
    FieldMapping(siteId = siteId, profileField = "gender", htmlName = "gender", htmlId = "gender", inputType = "select", required = true),
    FieldMapping(siteId = siteId, profileField = "occupation", htmlName = "occupation", htmlId = "job", inputType = "select"),
    FieldMapping(siteId = siteId, profileField = "religion", htmlName = "religion", htmlId = "religion", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "country", htmlName = "country", htmlId = "country", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "province", htmlName = "province", htmlId = "province", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "city", htmlName = "city", htmlId = "city", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "durationOfResidenceAbroad", htmlName = "duration_of_residence_abroad", htmlId = "residenceDuration", inputType = "text"),
    FieldMapping(siteId = siteId, profileField = "lastReturnDateToAfghanistan", htmlName = "last_return_date_to_afghanistan", htmlId = "lastReturnDate", inputType = "date", format = "yy/mm/dd"),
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
