package parser;

import java.time.LocalDate;

/** Offline parser: understands "tomorrow", "every month/week/day" and ordinals like "1st", "15th". */
public class RuleBasedTaskParser implements TaskParser {
    @Override
    public ParsedTask parse(String text, String today) {
        String t = text.trim();
        String lower = t.toLowerCase();
        String title = lower.startsWith("remind me to ") ? t.substring("remind me to ".length()) : t;

        String recurrence = null;
        if (lower.contains("every month") || lower.contains("monthly")) recurrence = "monthly";
        else if (lower.contains("every week") || lower.contains("weekly")) recurrence = "weekly";
        else if (lower.contains("every day") || lower.contains("daily")) recurrence = "daily";

        LocalDate base = LocalDate.parse(today);
        String due = null;
        if (lower.contains("tomorrow")) {
            due = base.plusDays(1).toString();
        } else {
            Integer day = findOrdinalDay(lower);
            if (day != null) due = nextOccurrence(base, day);
        }
        return new ParsedTask(title, t, due, recurrence);
    }

    private Integer findOrdinalDay(String lower) {
        for (String w : lower.split("[^a-z0-9]+")) {
            if (w.length() >= 3 && Character.isDigit(w.charAt(0))
                    && (w.endsWith("st") || w.endsWith("nd") || w.endsWith("rd") || w.endsWith("th"))) {
                try {
                    return Integer.parseInt(w.substring(0, w.length() - 2));
                } catch (NumberFormatException ignored) { }
            }
        }
        return null;
    }

    /** Next date (today or later) whose day-of-month is `day`; null if there is none in two months. */
    private String nextOccurrence(LocalDate base, int day) {
        if (day < 1 || day > 31) return null;
        LocalDate firstOfMonth = base.withDayOfMonth(1);
        for (int i = 0; i < 2; i++) {
            LocalDate month = firstOfMonth.plusMonths(i);
            if (day <= month.lengthOfMonth()) {
                LocalDate candidate = month.withDayOfMonth(day);
                if (!candidate.isBefore(base)) return candidate.toString();
            }
        }
        return null;
    }
}
