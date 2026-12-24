package com.ttanga.updatecontrol;
interface ICommandService {
    String getPackageState(String packageName);
    String setPackageDisabled(String packageName, boolean disabled);
    String getOtaFlag();
    String setOtaFlag(boolean disabled);
}
