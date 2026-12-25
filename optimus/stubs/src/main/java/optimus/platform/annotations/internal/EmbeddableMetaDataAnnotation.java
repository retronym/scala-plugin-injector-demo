package optimus.platform.annotations.internal;

import java.lang.annotation.*;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface EmbeddableMetaDataAnnotation {
  boolean isTrait() default false;
  boolean isObject() default false;
  boolean projected() default false;
}
