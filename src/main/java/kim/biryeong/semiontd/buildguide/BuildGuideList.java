package kim.biryeong.semiontd.buildguide;

import java.util.List;

/** Only the fields rendered by the list. Detailed action histories stay in the store. */
public record BuildGuideList(Page published, Page owned, List<Row> recent) {
    public static final int PAGE_SIZE = 4;
    public static final int RECENT_LIMIT = 5;

    public BuildGuideList {
        recent = List.copyOf(recent);
    }

    public record Page(int number, int count, List<Row> rows) {
        public Page {
            rows = List.copyOf(rows);
        }

        static int pageCount(int total) {
            return Math.max(1, Math.ceilDiv(total, PAGE_SIZE));
        }

        static Page from(List<BuildGuide> guides, int requested) {
            int count = pageCount(guides.size());
            int number = Math.clamp(requested, 1, count);
            return new Page(number, count, guides.stream().skip((long) (number - 1) * PAGE_SIZE)
                    .limit(PAGE_SIZE).map(Row::of).toList());
        }
    }

    public record Row(String code, String title, String authorName, int finalRound, boolean isPublic, int actionCount) {
        public static Row of(BuildGuide guide) {
            return new Row(guide.code(), guide.title(), guide.authorName(), guide.finalRound(),
                    guide.isPublic(), guide.actions().size());
        }
    }
}
