package parser;

/** Factory: the service/API never knows which concrete strategy it received. */
public final class ParserFactory {
    private ParserFactory() { }

    public static boolean keyPresent() {
        String k = System.getenv("LLM_API_KEY");
        return k != null && !k.isBlank();
    }

    public static TaskParser create(LlmClient client, boolean offline) {
        return offline ? new RuleBasedTaskParser() : new LlmTaskParser(client);
    }

    public static BreakdownStrategy breakdown(LlmClient client, boolean offline) {
        return offline ? new RuleBasedBreakdownStrategy() : new LlmBreakdownStrategy(client);
    }
}
