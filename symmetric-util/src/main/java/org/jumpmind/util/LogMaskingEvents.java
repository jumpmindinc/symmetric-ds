/**
 * Licensed to JumpMind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  JumpMind Inc licenses this file
 * to you under the GNU Affero General Public License, version 3.0 (AGPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU Affero General Public License,
 * version 3.0 (AGPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.util;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxy;

/**
 * Makes the exception of a logging event safe for an appender that reads it directly, as a pattern converter for the exception would not reach it. Used by the
 * appenders that keep or print stack traces, so an exception logged from anywhere is covered, including code that does not call
 * {@link LogMasking#safeThrowable(Throwable)} itself.
 */
public final class LogMaskingEvents {
    private LogMaskingEvents() {
    }

    /**
     * @return the event itself when masking is off or it has no exception, otherwise an event whose exception has been made safe by
     *         {@link LogMasking#safeThrowable(Throwable)}. An exception that cannot be rebuilt is left out, since its text is not known to be safe.
     */
    public static ILoggingEvent maskThrowable(ILoggingEvent event) {
        if (event == null || !LogMasking.isEnabled()) {
            return event;
        }
        IThrowableProxy proxy = event.getThrowableProxy();
        if (proxy == null) {
            return event;
        }
        IThrowableProxy safe = safeProxy(proxy);
        return new SymRollingFileAppender.WrappedLoggingEvent(event) {
            @Override
            public IThrowableProxy getThrowableProxy() {
                return safe;
            }
        };
    }

    private static IThrowableProxy safeProxy(IThrowableProxy proxy) {
        if (proxy instanceof ThrowableProxy throwableProxy && throwableProxy.getThrowable() != null) {
            return new ThrowableProxy(LogMasking.safeThrowable(throwableProxy.getThrowable()));
        }
        return null;
    }
}
