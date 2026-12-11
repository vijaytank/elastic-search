package app.elastic.esplugin.editor

import com.intellij.codeInspection.InspectionToolProvider
import com.intellij.codeInspection.LocalInspectionTool

/**
 * Provides inspection tools for Elasticsearch request files.
 */
class EsInspectionToolProvider : InspectionToolProvider {

    override fun getInspectionClasses(): Array<Class<out LocalInspectionTool>> {
        return arrayOf(EsJsonValidationInspection::class.java)
    }
}
