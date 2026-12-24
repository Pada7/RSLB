package com.rserene.chosen.server.auth.validate.entry;

import java.util.Locale;
import com.rserene.chosen.server.auth.service.FloodgateAuthentication;
import com.rserene.chosen.server.auth.validate.ValidateContext;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.flows.workflows.BaseFlows;
import com.rserene.chosen.server.flows.workflows.Signal;

public class WhitelistCheckFlows extends BaseFlows<ValidateContext> {
   private final RSLBCore core;

   public WhitelistCheckFlows(RSLBCore core) {
      this.core = core;
   }

   public Signal run(ValidateContext validateContext) {
      try {
         // Floodgate 名称可能被截断，绑定的 Java 名称也可能过期，不能认领按名预授权。
         boolean removed = !(validateContext.getBaseServiceAuthenticationResult() instanceof FloodgateAuthentication) && this.core
            .getCacheWhitelistHandler()
            .getCachedWhitelist()
            .remove(validateContext.getBaseServiceAuthenticationResult().getResponse().getName().toLowerCase(Locale.ROOT));
         if (removed) {
            this.core
               .getSqlManager()
               .getUserDataTable()
               .setWhitelist(
                  validateContext.getBaseServiceAuthenticationResult().getResponse().getId(),
                  validateContext.getBaseServiceAuthenticationResult().getServiceConfig().getId(),
                  true
               );
         }

         if (!validateContext.getBaseServiceAuthenticationResult().getServiceConfig().isWhitelist()) {
            return Signal.PASSED;
         }

         if (this.core
            .getSqlManager()
            .getUserDataTable()
            .hasWhitelist(
               validateContext.getBaseServiceAuthenticationResult().getResponse().getId(),
               validateContext.getBaseServiceAuthenticationResult().getServiceConfig().getId()
            )) {
            return Signal.PASSED;
         }

         validateContext.setDisallowMessage(this.core.getLanguageHandler().getMessage("auth_validate_failed_no_whitelist"));
         return Signal.TERMINATED;
      } catch (Throwable $ex) {
         throw com.rserene.chosen.server.util.ValueUtil.sneakyThrow($ex);
      }
   }
}
