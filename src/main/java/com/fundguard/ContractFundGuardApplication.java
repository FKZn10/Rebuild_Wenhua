package com.fundguard;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan({
        "com.fundguard.mapper",
        "com.fundguard.workflow.mapper",
        "com.fundguard.construction.mapper"
})
public class ContractFundGuardApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContractFundGuardApplication.class, args);
    }
}
