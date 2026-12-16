package tv.kenley.cloudprnt.jobs;

/** Tells printers that a job is waiting, so they poll at once rather than on their next poll. */
interface Triggers {
  /** Triggers that do nothing: printers find jobs on their next poll. */
  Triggers NONE = mac -> {};

  /**
   * Tells the printer with {@code mac}, in the stored form, to poll. Best effort: never throws, as
   * the printer polls on its own anyway.
   */
  void requestPost(String mac);
}
