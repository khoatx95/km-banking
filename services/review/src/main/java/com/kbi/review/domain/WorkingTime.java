package com.kbi.review.domain;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * The working hours of the reviewers: Monday to Friday, 08:00 to 17:00 in Vietnam. Public holidays
 * are not known (DEC-032).
 */
public final class WorkingTime {
  private static final ZoneId BANK = ZoneId.of("Asia/Ho_Chi_Minh");
  private static final LocalTime START = LocalTime.of(8, 0);
  private static final LocalTime END = LocalTime.of(17, 0);

  private WorkingTime() {}

  /** The moment when {@code work} of working time has passed after {@code from}. */
  public static Instant after(Instant from, Duration work) {
    ZonedDateTime at = next(from.atZone(BANK));
    Duration left = work;
    while (true) {
      Duration today = Duration.between(at, at.with(END));
      if (left.compareTo(today) <= 0) {
        return at.plus(left).toInstant();
      }
      left = left.minus(today);
      at = next(at.with(END));
    }
  }

  /** The first working moment from {@code at} on; the end of a day is not one. */
  private static ZonedDateTime next(ZonedDateTime at) {
    ZonedDateTime moment = at;
    if (!moment.toLocalTime().isBefore(END)) {
      moment = moment.plusDays(1).with(START);
    } else if (moment.toLocalTime().isBefore(START)) {
      moment = moment.with(START);
    }
    while (moment.getDayOfWeek() == DayOfWeek.SATURDAY
        || moment.getDayOfWeek() == DayOfWeek.SUNDAY) {
      moment = moment.plusDays(1).with(START);
    }
    return moment;
  }
}
