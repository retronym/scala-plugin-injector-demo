package optimus.platform;

import java.lang.annotation.*;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
public @interface embeddable {
  boolean projected() default false;
}
