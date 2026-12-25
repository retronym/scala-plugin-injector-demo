package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.CLASS)
@Target({ElementType.METHOD})
public @interface async {
  boolean exposeArgTypes() default false;
  boolean traceAlways() default false;
}
