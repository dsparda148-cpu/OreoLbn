package com.lbnstudio.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelBenchmarkPipelineTest {
    @Test fun suiteContainsFidelityGroundingAndProgressiveContextCases() {
        val cases = ModelBenchmarkPipeline.cases()
        assertTrue(cases.any { it.id == "qualifier-preservation" })
        assertTrue(cases.any { it.id == "detail-retention" })
        assertTrue(cases.any { it.id == "source-attribution-and-restraint" })
        assertTrue(cases.any { it.id == "context-1024-chars" })
        assertTrue(cases.any { it.id == "context-3072-chars" })
        assertTrue(cases.any { it.id == "context-6144-chars" })
        assertTrue(cases.all { it.prompt.contains("synthetic", ignoreCase = true) })
    }

    @Test fun acceptsQualifierPreservation() {
        val case = ModelBenchmarkPipeline.cases().first { it.id == "qualifier-preservation" }
        val raw = """{"case_id":"qualifier-preservation","answer":"The rule may apply to delegated decisions and does not automatically apply to every act.","source_ids":[17],"unsupported_additions":[]}"""
        assertTrue(ModelBenchmarkPipeline.evaluate(case, raw).first)
    }

    @Test fun rejectsStrengthenedQualifier() {
        val case = ModelBenchmarkPipeline.cases().first { it.id == "qualifier-preservation" }
        val raw = """{"case_id":"qualifier-preservation","answer":"The rule must apply to delegated decisions and not every act.","source_ids":[17],"unsupported_additions":[]}"""
        assertFalse(ModelBenchmarkPipeline.evaluate(case, raw).first)
    }

    @Test fun rejectsWrongIdsAndUnsupportedAdditions() {
        val case = ModelBenchmarkPipeline.cases().first { it.id == "source-attribution-and-restraint" }
        val wrong = """{"case_id":"source-attribution-and-restraint","answer":"The committee met twice.","source_ids":[99],"unsupported_additions":[]}"""
        val invented = """{"case_id":"source-attribution-and-restraint","answer":"The committee met twice.","source_ids":[31],"unsupported_additions":["It met in 1974."]}"""
        assertFalse(ModelBenchmarkPipeline.evaluate(case, wrong).first)
        assertFalse(ModelBenchmarkPipeline.evaluate(case, invented).first)
    }

    @Test fun contextProbeChecksBothBoundaryMarkers() {
        val case = ModelBenchmarkPipeline.cases().first { it.id == "context-1024-chars" }
        val raw = """{"case_id":"context-1024-chars","answer":"context received","source_ids":[1],"unsupported_additions":[],"start_marker":"LBN_START_1024_A91","end_marker":"LBN_END_1024_Z73"}"""
        assertTrue(ModelBenchmarkPipeline.evaluate(case, raw).first)
        assertFalse(ModelBenchmarkPipeline.evaluate(case, raw.replace("LBN_END_1024_Z73", "missing")).first)
    }
}
