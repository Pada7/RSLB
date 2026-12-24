package com.rserene.chosen.server.service;

import org.jetbrains.annotations.ApiStatus;

@ApiStatus.NonExtendable
public enum ServiceType {
   OFFICIAL(true),
   LITTLESKIN(true),
   FLOODGATE(false);

   private final boolean yggdrasilService;

   ServiceType(boolean yggdrasilService) {
      this.yggdrasilService = yggdrasilService;
   }

   public boolean isYggdrasilService() {
      return this.yggdrasilService;
   }
}
