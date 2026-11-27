package app;

import parser.LlmClient;

/** Test double for bad behaviour: returns a given bad reply, or throws when reply == null (timeout). */
public class FaultyLlmClient implements LlmClient {
    private final String badReply;
    private int calls = 0;

    public FaultyLlmClient(String badReply) { this.badReply = badReply; }

    public static FaultyLlmClient throwing() { return new FaultyLlmClient(null); }

    @Override
    public String complete(String prompt) {
        calls++;
        if (badReply == null) throw new RuntimeException("simulated timeout");
        return badReply;
    }
    public int getCalls() { return calls; }
}
