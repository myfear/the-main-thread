package com.themainthread.jeveration;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;

@QuarkusIntegrationTest
@QuarkusTestResource(value = FixtureWorker.class, restrictToAnnotatedClass = true)
public class JobResourceIT extends JobResourceTest {
}
