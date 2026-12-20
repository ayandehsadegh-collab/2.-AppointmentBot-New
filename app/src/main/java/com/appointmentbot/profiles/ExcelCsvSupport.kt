package com.appointmentbot.profiles

/**
 * CSV import/export aligned with PROFILE_EXPORT_COLUMNS.
 * Excel can open/save this as .csv; full XLSX binary is optional later.
 */
object ExcelCsvSupport {

    fun exportCsv(profiles: List<Profile>): String {
        val header = PROFILE_EXPORT_COLUMNS.joinToString(",")
        val lines = profiles.map { p ->
            PROFILE_EXPORT_COLUMNS.joinToString(",") { col ->
                escape(valueFor(p, col))
            }
        }
        return (listOf(header) + lines).joinToString("\n")
    }

    fun parseCsv(raw: String): List<ProfileDraft> {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val headers = splitCsvLine(lines.first()).map { it.trim().lowercase() }
        return lines.drop(1).mapNotNull { line ->
            val cols = splitCsvLine(line)
            if (cols.all { it.isBlank() }) return@mapNotNull null
            fun col(name: String): String {
                val i = headers.indexOf(name.lowercase())
                return if (i in cols.indices) cols[i].trim() else ""
            }
            ProfileDraft(
                id = col("profile_id").ifBlank { null },
                displayName = col("display_name").ifBlank {
                    listOf(col("name"), col("surname")).filter { it.isNotBlank() }.joinToString(" ")
                },
                name = col("name"),
                surname = col("surname"),
                fathersName = col("fathers_name"),
                grandfathersName = col("grandfathers_name"),
                mothersName = col("mothers_name"),
                dateOfBirth = col("date_of_birth"),
                gender = col("gender"),
                occupation = col("occupation"),
                religion = col("religion"),
                country = col("country"),
                province = col("province"),
                city = col("city"),
                durationOfResidenceAbroad = col("duration_of_residence_abroad"),
                lastReturnDateToAfghanistan = col("last_return_date_to_afghanistan"),
                currentResidenced = col("current_residenced"),
                numberOfChildren = col("Number_of_children").ifBlank { col("number_of_children") },
                chNames = col("Ch_names").ifBlank { col("ch_names") },
                maritalStatus = col("marital_status"),
                motherTongue = col("mother_tongue"),
                thumbprint = col("thumbprint"),
                phoneNumber = col("phone_number"),
                emailAddress = col("email_address"),
                postAddress = col("post_address"),
                team = col("team"),
                team2Detail = col("team2_detail"),
                team3Detail = col("team3_detail"),
                foreignDocumentNumber = col("foreign_document_number"),
            )
        }
    }

    fun templateCsv(): String = PROFILE_EXPORT_COLUMNS.joinToString(",") + "\n"

    private fun valueFor(p: Profile, col: String): String = when (col) {
        "profile_id" -> p.id
        "display_name" -> p.displayName
        "name" -> p.name
        "surname" -> p.surname
        "fathers_name" -> p.fathersName
        "grandfathers_name" -> p.grandfathersName
        "mothers_name" -> p.mothersName
        "date_of_birth" -> p.dateOfBirth
        "gender" -> p.gender
        "occupation" -> p.occupation
        "religion" -> p.religion
        "country" -> p.country
        "province" -> p.province
        "city" -> p.city
        "duration_of_residence_abroad" -> p.durationOfResidenceAbroad
        "last_return_date_to_afghanistan" -> p.lastReturnDateToAfghanistan
        "current_residenced" -> p.currentResidenced
        "Number_of_children" -> p.numberOfChildren
        "Ch_names" -> p.chNames
        "marital_status" -> p.maritalStatus
        "mother_tongue" -> p.motherTongue
        "thumbprint" -> p.thumbprint
        "phone_number" -> p.phoneNumber
        "email_address" -> p.emailAddress
        "post_address" -> p.postAddress
        "team" -> p.team
        "team2_detail" -> p.team2Detail
        "team3_detail" -> p.team3Detail
        "foreign_document_number" -> p.foreignDocumentNumber
        else -> ""
    }

    private fun escape(s: String): String {
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQ = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && inQ && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"'); i++
                }
                c == '"' -> inQ = !inQ
                c == ',' && !inQ -> {
                    out.add(cur.toString()); cur.clear()
                }
                else -> cur.append(c)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }
}
