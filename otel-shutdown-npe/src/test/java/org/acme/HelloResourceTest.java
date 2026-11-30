package org.acme;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
class HelloResourceTest {
  @Test
  void hello() {
    given().when().get("/hello").then().statusCode(200).body(is("hello"));
  }
}
