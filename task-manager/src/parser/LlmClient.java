package parser;

/** Network boundary. The real one calls a provider; tests plug in fakes. Throws unchecked on failure. */
public interface LlmClient {
    String complete(String prompt);
}
