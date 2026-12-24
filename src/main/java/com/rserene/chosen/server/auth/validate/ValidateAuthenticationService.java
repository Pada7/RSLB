package com.rserene.chosen.server.auth.validate;

import java.util.Arrays;
import com.rserene.chosen.server.auth.service.BaseServiceAuthenticationResult;
import com.rserene.chosen.server.auth.validate.entry.AssignInGameFlows;
import com.rserene.chosen.server.auth.validate.entry.InitialLoginDataFlows;
import com.rserene.chosen.server.auth.validate.entry.NameAllowedRegularCheckFlows;
import com.rserene.chosen.server.auth.validate.entry.WhitelistCheckFlows;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.flows.workflows.SequenceFlows;
import com.rserene.chosen.server.flows.workflows.Signal;

public class ValidateAuthenticationService {
   private final RSLBCore core;
   private final SequenceFlows<ValidateContext> accountChecks;
   private final AssignInGameFlows assign;

   public ValidateAuthenticationService(RSLBCore core) {
      this.core = core;
      this.accountChecks = new SequenceFlows<>(
         Arrays.asList(new InitialLoginDataFlows(core), new NameAllowedRegularCheckFlows(core), new WhitelistCheckFlows(core))
      );
      this.assign = new AssignInGameFlows(core);
   }

   public ValidateAuthenticationResult checkIn(BaseServiceAuthenticationResult baseServiceAuthenticationResult) {
      return checkIn(baseServiceAuthenticationResult, true);
   }

   // 已绑定时只登记、校验基岩账号，不分配或覆盖其独立档案。
   public ValidateAuthenticationResult checkIn(BaseServiceAuthenticationResult baseServiceAuthenticationResult, boolean assignProfile) {
      ValidateContext context = new ValidateContext(baseServiceAuthenticationResult);
      Signal run = this.accountChecks.run(context);
      if (run == Signal.PASSED && assignProfile) {
         run = this.assign.run(context);
      }
      if (run == Signal.PASSED) {
         if (context.isNeedWait()) {
            try {
               Thread.sleep(500L);
            } catch (InterruptedException e) {
               this.core.logDebug(e);
            }
         }

         return ValidateAuthenticationResult.ofAllowed(context.getInGameProfile());
      } else {
         return ValidateAuthenticationResult.ofDisallowed(context.getDisallowMessage());
      }
   }
}
