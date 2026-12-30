package com.jobhuntagent.app.llm;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Stands in for the Claude program, in a process of its own. Its answers have the shape of
 * real ones. It checks what it was given and answers "wrong ..." if that is not as expected.
 */
class FakeClaude {

	public static void main(String[] args) throws IOException, InterruptedException {
		String prompt = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
		List<String> arguments = List.of(args);
		PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
		out.print(switch (args[0]) {
			case "ANSWERS" -> answer(arguments, prompt);
			case "SIGNED_OUT" -> """
					{"is_error":true,"subtype":"success","api_error_status":null,"api_error":"no_credential",
					"result":"Not logged in"}""";
			case "LIMIT_REACHED" -> """
					{"is_error":true,"subtype":"success","api_error_status":429,"result":"You've hit your limit"}""";
			case "BROKEN" -> "Segmentation fault";
			case "SLEEPS" -> {
				Thread.sleep(60_000);
				yield "";
			}
			default -> "";
		});
	}

	private static String answer(List<String> arguments, String prompt) {
		String tools = arguments.get(arguments.indexOf("--tools") + 1);
		int schema = arguments.indexOf("--json-schema");
		String text = "Hello – ₹";
		if (!tools.isEmpty() || !arguments.get(arguments.indexOf("--setting-sources") + 1).isEmpty()) {
			text = "wrong: an empty argument was lost";
		}
		else if (schema < 0 && !prompt.equals("Grüße, \"₹\"?")) {
			text = "wrong prompt";
		}
		else if (arguments.contains("--bare")) {
			text = "wrong: --bare does not use the subscription";
		}
		// Only ASCII is safe in an argument on every system, so the end of the schema is not compared.
		boolean schemaArrived = schema >= 0 && arguments.get(schema + 1)
			.startsWith("{\"type\":\"object\",\"properties\":{\"score\":{\"type\":\"integer\",\"description\":\"say \\\"ten\\\" ");
		return """
				{"is_error":false,"subtype":"success","result":"%s",%s"total_cost_usd":0.002,
				"usage":{"input_tokens":2,"cache_creation_input_tokens":10,"cache_read_input_tokens":0,"output_tokens":5}}"""
			.formatted(text, schemaArrived ? "\"structured_output\":{\"score\":7}," : "");
	}

}
