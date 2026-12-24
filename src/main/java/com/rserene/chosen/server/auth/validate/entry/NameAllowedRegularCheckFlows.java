package com.rserene.chosen.server.auth.validate.entry;

import java.util.regex.Pattern;
import com.rserene.chosen.server.util.Pair;
import com.rserene.chosen.server.util.ValueUtil;
import com.rserene.chosen.server.auth.validate.ValidateContext;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.flows.workflows.BaseFlows;
import com.rserene.chosen.server.flows.workflows.Signal;

public class NameAllowedRegularCheckFlows extends BaseFlows<ValidateContext> {
   private final RSLBCore core;

   public NameAllowedRegularCheckFlows(RSLBCore core) {
      this.core = core;
   }

   public Signal run(ValidateContext validateContext) {
      // Floodgate 已校验并添加前缀，Java 的名称正则仍用于 Java 账号和改名指令。
      if (validateContext.getBaseServiceAuthenticationResult().getServiceConfig().getServiceType()
            == com.rserene.chosen.server.service.ServiceType.FLOODGATE) {
         return Signal.PASSED;
      }
      String nameAllowedRegular = this.core.getPluginConfig().getNameAllowedRegular();
      if (ValueUtil.isEmpty(nameAllowedRegular)) {
         return Signal.PASSED;
      } else if (!Pattern.matches(nameAllowedRegular, validateContext.getBaseServiceAuthenticationResult().getResponse().getName())) {
         validateContext.setDisallowMessage(
            this.core
               .getLanguageHandler()
               .getMessage(
                  "auth_validate_failed_username_mismatch",
                  new Pair("name", validateContext.getBaseServiceAuthenticationResult().getResponse().getName()),
                  new Pair("regular", nameAllowedRegular)
               )
         );
         return Signal.TERMINATED;
      } else {
         return Signal.PASSED;
      }
   }
}
