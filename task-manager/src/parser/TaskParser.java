package parser;

/** Strategy: turns free text into a ParsedTask. Plug in any implementation. */
public interface TaskParser {
    ParsedTask parse(String text, String today);
}
