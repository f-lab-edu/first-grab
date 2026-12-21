package com.firstgrab;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "admission.enabled=false")
class FirstGrabApplicationTests {

    @Test
    void contextLoads() {
    }

}
