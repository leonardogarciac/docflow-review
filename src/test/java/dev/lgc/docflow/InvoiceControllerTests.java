package dev.lgc.docflow;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InvoiceController.class)
class InvoiceControllerTests {

	@Autowired
	private MockMvc mockMvc;

	private org.springframework.test.web.servlet.ResultActions check(String json) throws Exception {
		return this.mockMvc.perform(post("/invoices/check").contentType(MediaType.APPLICATION_JSON).content(json));
	}

	@Test
	void importesQueCuadranDevuelvenConsistent() throws Exception {
		check("""
				{"subtotal": "159.80", "taxRate": "21", "taxAmount": "33.56", "total": "193.36"}
				""")
			.andExpect(status().isOk())
			.andExpect(content().json("""
					{"consistent": true, "expectedTaxAmount": "33.56", "expectedTotal": "193.36", "issues": []}
					""", true));
	}

	@Test
	void aceptaImportesComoNumerosJson() throws Exception {
		check("""
				{"subtotal": 1000.00, "taxRate": 21, "taxAmount": 210.00, "total": 1210.00}
				""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.consistent").value(true));
	}

	@Test
	void totalIncorrectoDevuelveTotalMismatch() throws Exception {
		check("""
				{"subtotal": "1000.00", "taxRate": "21", "taxAmount": "210.00", "total": "1120.00"}
				""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.consistent").value(false))
			.andExpect(jsonPath("$.expectedTotal").value("1210.00"))
			.andExpect(jsonPath("$.issues.length()").value(1))
			.andExpect(jsonPath("$.issues[0].code").value("TOTAL_MISMATCH"))
			.andExpect(jsonPath("$.issues[0].message").isNotEmpty());
	}

	@Test
	void ivaIncorrectoDevuelveTaxMismatch() throws Exception {
		check("""
				{"subtotal": "1000.00", "taxRate": "21", "taxAmount": "201.00", "total": "1201.00"}
				""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.consistent").value(false))
			.andExpect(jsonPath("$.expectedTaxAmount").value("210.00"))
			.andExpect(jsonPath("$.issues.length()").value(1))
			.andExpect(jsonPath("$.issues[0].code").value("TAX_MISMATCH"));
	}

	@Test
	void faltaUnCampoDevuelve400() throws Exception {
		check("""
				{"subtotal": "1000.00", "taxRate": "21", "total": "1210.00"}
				""")
			.andExpect(status().isBadRequest());
	}

	@Test
	void importeNoNumericoDevuelve400() throws Exception {
		check("""
				{"subtotal": "mil", "taxRate": "21", "taxAmount": "210.00", "total": "1210.00"}
				""")
			.andExpect(status().isBadRequest());
	}

	@Test
	void tipoNegativoDevuelve400() throws Exception {
		check("""
				{"subtotal": "1000.00", "taxRate": "-21", "taxAmount": "210.00", "total": "1210.00"}
				""")
			.andExpect(status().isBadRequest());
	}

	@Test
	void cuerpoVacioDevuelve400() throws Exception {
		this.mockMvc.perform(post("/invoices/check").contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isBadRequest());
	}

}
