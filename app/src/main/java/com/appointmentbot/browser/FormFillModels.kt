package com.appointmentbot.browser

import com.appointmentbot.automation.BirthDateFormat
import com.appointmentbot.profiles.FieldMapping
import com.appointmentbot.profiles.Profile

enum class FillStatus {
    OK, MISSING_VALUE, INVALID, NOT_FOUND, NEEDS_REVIEW, FILE
}

data class FillPreviewRow(
    val profileField: String,
    val htmlName: String,
    val htmlId: String,
    val inputType: String,
    val rawValue: String,
    val displayValue: String,
    val status: FillStatus,
    val required: Boolean,
)

data class FillPlan(
    val profileId: String,
    val profileLabel: String,
    val siteId: String,
    val rows: List<FillPreviewRow>,
) {
    val okCount get() = rows.count { it.status == FillStatus.OK || it.status == FillStatus.FILE }
    val problemCount get() = rows.count {
        it.status == FillStatus.MISSING_VALUE || it.status == FillStatus.INVALID || it.status == FillStatus.NOT_FOUND
    }
}

object FormFillPlanner {
    fun plan(
        profile: Profile,
        mappings: List<FieldMapping>,
        fieldValues: Map<String, String>,
        hasTazkiraDocument: Boolean,
    ): FillPlan {
        val rows = mappings.map { m ->
            if (m.inputType == "file" || m.profileField == "document_tazkira") {
                FillPreviewRow(
                    profileField = m.profileField,
                    htmlName = m.htmlName,
                    htmlId = m.htmlId,
                    inputType = "file",
                    rawValue = if (hasTazkiraDocument) "[file]" else "",
                    displayValue = if (hasTazkiraDocument) "فایل پیوست‌شده" else "—",
                    status = if (hasTazkiraDocument) FillStatus.FILE else if (m.required) FillStatus.MISSING_VALUE else FillStatus.NEEDS_REVIEW,
                    required = m.required,
                )
            } else {
                val raw = fieldValues[m.profileField].orEmpty().trim()
                val isDob = m.profileField == "dateOfBirth" || m.htmlName == "date_of_birth" ||
                    m.inputType == "date" && m.htmlName.contains("birth", ignoreCase = true)
                val valueForSite = if (isDob || m.inputType == "date") {
                    BirthDateFormat.toSiteFormat(raw) ?: raw
                } else raw

                val status = when {
                    raw.isBlank() && m.required -> FillStatus.MISSING_VALUE
                    raw.isBlank() -> FillStatus.NEEDS_REVIEW
                    isDob && BirthDateFormat.toSiteFormat(raw) == null -> FillStatus.INVALID
                    m.inputType == "date" && !isDob && BirthDateFormat.toSiteFormat(raw) == null &&
                        !ISO_DATE.matches(raw) -> FillStatus.INVALID
                    m.inputType == "email" && raw.isNotBlank() && !EMAIL.matches(raw) -> FillStatus.INVALID
                    else -> FillStatus.OK
                }
                FillPreviewRow(
                    profileField = m.profileField,
                    htmlName = m.htmlName,
                    htmlId = m.htmlId,
                    inputType = m.inputType,
                    rawValue = raw,
                    displayValue = if (status == FillStatus.OK && valueForSite.isNotBlank()) valueForSite else raw.ifBlank { "—" },
                    status = status,
                    required = m.required,
                )
            }
        }
        return FillPlan(
            profileId = profile.id,
            profileLabel = profile.displayName.ifBlank { "${profile.name} ${profile.surname}" },
            siteId = mappings.firstOrNull()?.siteId.orEmpty(),
            rows = rows,
        )
    }

    /** JS that sets form fields using site-ready values (dates as yy/mm/dd). */
    fun buildFillJavaScript(plan: FillPlan): String {
        val pairs = plan.rows.filter {
            (it.status == FillStatus.OK || it.status == FillStatus.NEEDS_REVIEW) &&
                it.inputType != "file" && it.displayValue.isNotBlank() && it.displayValue != "—"
        }
        val items = pairs.joinToString(",") { row ->
            val v = if (row.profileField == "dateOfBirth" || row.htmlName == "date_of_birth") {
                BirthDateFormat.toSiteFormat(row.rawValue) ?: row.displayValue
            } else if (row.inputType == "date") {
                BirthDateFormat.toSiteFormat(row.rawValue) ?: row.displayValue
            } else {
                row.displayValue
            }
            "{name:'${escapeJs(row.htmlName)}',id:'${escapeJs(row.htmlId)}',value:'${escapeJs(v)}'}"
        }
        return """
        (function(){
          var items = [$items];
          var results = [];
          items.forEach(function(it){
            var el = null;
            if (it.name) {
              var byName = document.getElementsByName(it.name);
              if (byName && byName.length) el = byName[0];
            }
            if (!el && it.id) el = document.getElementById(it.id);
            if (!el) { results.push({name:it.name, ok:false, reason:'not-found'}); return; }
            try {
              if (el.tagName === 'SELECT') {
                el.value = it.value;
                for (var j=0;j<el.options.length;j++){
                  if (el.options[j].value===it.value || el.options[j].text===it.value){ el.selectedIndex=j; break; }
                }
                el.dispatchEvent(new Event('change',{bubbles:true}));
              } else {
                el.focus();
                el.value = it.value;
                el.dispatchEvent(new Event('input',{bubbles:true}));
                el.dispatchEvent(new Event('change',{bubbles:true}));
              }
              results.push({name:it.name, ok:true});
            } catch(e) {
              results.push({name:it.name, ok:false, reason:String(e)});
            }
          });
          return JSON.stringify(results);
        })();
        """.trimIndent()
    }

    private fun escapeJs(s: String): String =
        s.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\n", "\\n")
            .replace("\r", "")

    private val ISO_DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
}
