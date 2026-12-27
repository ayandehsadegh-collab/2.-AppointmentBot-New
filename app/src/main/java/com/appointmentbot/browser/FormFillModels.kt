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
                val v = fieldValues[m.profileField].orEmpty().trim()
                val isDate = m.inputType == "date" || m.profileField == "dateOfBirth" || m.htmlName == "date_of_birth"
                val siteDate = if (isDate) BirthDateFormat.toSiteFormat(v) else null
                val status = when {
                    v.isBlank() && m.required -> FillStatus.MISSING_VALUE
                    v.isBlank() -> FillStatus.NEEDS_REVIEW
                    isDate && siteDate == null -> FillStatus.INVALID
                    m.inputType == "email" && v.isNotBlank() && !EMAIL.matches(v) -> FillStatus.INVALID
                    else -> FillStatus.OK
                }
                val forDisplay = siteDate ?: v
                FillPreviewRow(
                    profileField = m.profileField,
                    htmlName = m.htmlName,
                    htmlId = m.htmlId,
                    inputType = m.inputType,
                    rawValue = v,
                    displayValue = mask(m.profileField, forDisplay),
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

    fun mask(field: String, value: String): String {
        if (value.isBlank()) return "—"
        return when (field) {
            "phoneNumber", "emailAddress", "foreignDocumentNumber" ->
                if (value.length <= 4) "****" else value.take(2) + "****" + value.takeLast(2)
            else -> value
        }
    }

    fun buildFillJavaScript(plan: FillPlan): String {
        val items = plan.rows.filter {
            it.status == FillStatus.OK && it.inputType != "file" && it.rawValue.isNotBlank()
        }
        val jsonItems = items.joinToString(",") { row ->
            val name = escapeJs(row.htmlName)
            val id = escapeJs(row.htmlId)
            val siteVal = if (row.inputType == "date" || row.profileField == "dateOfBirth" || row.htmlName == "date_of_birth") {
                BirthDateFormat.toSiteFormat(row.rawValue) ?: row.rawValue
            } else row.rawValue
            val value = escapeJs(siteVal)
            val type = escapeJs(row.inputType)
            "{name:'$name',id:'$id',value:'$value',type:'$type'}"
        }
        return """
        (function(){
          var items = [$jsonItems];
          var results = [];
          function setVal(el, value) {
            if (!el) return false;
            try {
              if (el.tagName === 'SELECT') {
                var opts = el.options;
                for (var j=0;j<opts.length;j++){
                  if (opts[j].value===value || opts[j].text===value){ el.selectedIndex=j; break; }
                }
                el.value = value;
                el.dispatchEvent(new Event('change',{bubbles:true}));
                return true;
              }
              el.focus();
              el.value = value;
              el.dispatchEvent(new Event('input',{bubbles:true}));
              el.dispatchEvent(new Event('change',{bubbles:true}));
              return true;
            } catch(e) { return false; }
          }
          items.forEach(function(it){
            var el = null;
            if (it.name) {
              var byName = document.getElementsByName(it.name);
              if (byName && byName.length) el = byName[0];
            }
            if (!el && it.id) el = document.getElementById(it.id);
            if (!el) { results.push({name:it.name, ok:false, reason:'not-found'}); return; }
            results.push({name:it.name, ok:setVal(el, it.value)});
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

    private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
}
