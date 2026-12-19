package school.hei.haapi.service.timetable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The promotions an import covers, with the ref of the promotion of each of their groups.
 *
 * @param promotionIds empty when the import covers all the promotions
 */
public record ImportScope(
    boolean allPromotions,
    List<String> promotionIds,
    Set<String> promotionRefs,
    Map<String, String> promotionRefByGroupId) {

  public Set<String> groupIds() {
    return promotionRefByGroupId.keySet();
  }
}
