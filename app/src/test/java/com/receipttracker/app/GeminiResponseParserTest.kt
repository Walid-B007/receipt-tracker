package com.receipttracker.app

import com.receipttracker.app.data.remote.GeminiResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiResponseParserTest {

    @Test
    fun parsesStructuredCandidatePayloadAndNormalizesCategory() {
        val responseBody = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "{\"storeName\":\"Fresh Mart\",\"purchaseDate\":\"2026-12-28\",\"currency\":\"usd\",\"tax\":0.85,\"discounts\":1.00,\"total\":11.83,\"items\":[{\"rawText\":\"BNLS CHKN BRST\",\"name\":\"Boneless Chicken Breast\",\"quantity\":1.5,\"unit\":\"lb\",\"unitPrice\":5.99,\"totalPrice\":8.99,\"category\":\"meat_seafood\"},{\"rawText\":\" mystery item \",\"name\":\"\",\"quantity\":1,\"totalPrice\":2.99,\"category\":\"UNKNOWN_CAT\"}]}"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiResponseParser.parseExtractionResponse(responseBody)

        assertEquals("Fresh Mart", result.storeName)
        assertEquals("2026-12-28", result.purchaseDate)
        assertEquals("USD", result.currency)
        assertEquals(2, result.items.size)
        assertEquals("MEAT_SEAFOOD", result.items[0].category)
        assertEquals("OTHER", result.items[1].category)
        assertEquals("mystery item", result.items[1].name)
    }

    @Test
    fun stripsMarkdownCodeFencesWhenPresent() {
        val responseBody = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "```json\n{\"storeName\":\"Aldi\",\"currency\":\"EUR\",\"tax\":0,\"discounts\":0,\"total\":3.5,\"items\":[]}\n```"
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val result = GeminiResponseParser.parseExtractionResponse(responseBody)
        assertEquals("Aldi", result.storeName)
        assertEquals("EUR", result.currency)
        assertEquals(3.5, result.total, 0.001)
    }

    @Test
    fun extractsApiErrorMessage() {
        val errorJson = """
            {
              "error": {
                "code": 400,
                "message": "API key not valid. Please pass a valid API key."
              }
            }
        """.trimIndent()

        val msg = GeminiResponseParser.parseErrorMessage(errorJson)
        assertTrue(msg?.contains("API key not valid") == true)
    }

    @Test
    fun joinsSplitPartsAndSkipsThoughts() {
        val responseBody = """
            {"candidates":[{"content":{"parts":[
              {"text":"Checking {the} prices","thought":true},
              {"text":"{\"storeName\":\"Whole "},
              {"text":"Foods\",\"total\":5,\"items\":[]}"}
            ]}}]}
        """.trimIndent()

        val result = GeminiResponseParser.parseExtractionResponse(responseBody, "GBP")
        assertEquals("Whole Foods", result.storeName)
        assertEquals("GBP", result.currency)
    }
}
